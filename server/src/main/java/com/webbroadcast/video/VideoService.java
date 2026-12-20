package com.webbroadcast.video;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;

import com.webbroadcast.media.MediaInfo;
import com.webbroadcast.media.MediaInspector;
import com.webbroadcast.moderation.Profanity;
import com.webbroadcast.storage.VideoStorage;
import com.webbroadcast.user.NotOwnerException;
import com.webbroadcast.user.User;
import com.webbroadcast.user.UserService;

@Service
public class VideoService {

	public static final List<String> ALLOWED_EXTENSIONS = List.of("mp4", "mov", "mkv", "webm", "avi");
	public static final int PAGE_SIZE = 20;

	private final VideoRepository repository;
	private final VideoStorage storage;
	private final MediaInspector inspector;
	private final UserService userService;
	private final VideoUploadProperties limits;

	VideoService(VideoRepository repository, VideoStorage storage, MediaInspector inspector,
			UserService userService, VideoUploadProperties limits) {
		this.repository = repository;
		this.storage = storage;
		this.inspector = inspector;
		this.userService = userService;
		this.limits = limits;
	}

	/**
	 * Original을 저장하고 실제 영상인지 확인한 뒤 처리 중 상태의 Video를 만든다.
	 * 처리 중인 Video가 곧 변환 대기열이므로, 변환 워커가 가져가 이어서 변환한다 (ADR-0004).
	 */
	public Video upload(UUID ownerId, MultipartFile file, String rawTitle, String rawDescription) {
		// 이메일 인증을 마친 회원만 올린다 (파일을 받기 전에 거절한다)
		userService.requireVerified(ownerId);
		String title = validTitle(rawTitle);
		String description = validDescription(rawDescription);
		if (file == null || file.isEmpty()) {
			throw new InvalidUploadException("영상 파일을 선택해 주세요.");
		}
		String extension = extensionOf(file.getOriginalFilename());
		if (!ALLOWED_EXTENSIONS.contains(extension)) {
			throw new InvalidUploadException("지원하지 않는 파일 형식입니다. (" + String.join(", ", ALLOWED_EXTENSIONS) + ")");
		}
		checkLimits(ownerId, file.getSize());

		UUID id = UUID.randomUUID();
		Path original = storage.originalPath(id, extension);
		MediaInfo info;
		try {
			file.transferTo(original);
			info = inspector.inspect(original).orElse(null);
		}
		catch (IOException e) {
			storage.deleteOriginal(id, extension);
			throw new UncheckedIOException(e);
		}
		catch (InterruptedException e) {
			storage.deleteOriginal(id, extension);
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
		if (info == null) {
			storage.deleteOriginal(id, extension);
			throw new InvalidUploadException("영상 파일을 읽을 수 없습니다. 손상되었거나 영상이 아닌 파일입니다.");
		}

		User owner = userService.get(ownerId);
		Video video = repository.save(
				Video.uploaded(id, owner, title, description, extension, file.getSize(), info.durationSeconds()));
		return video;
	}

	/**
	 * Original을 디스크에 쓰기 전에 업로드 제한을 확인한다 (VideoUploadProperties).
	 * 동시에 올린 업로드끼리는 서로의 크기를 모르므로 총용량을 조금 넘을 수 있다.
	 */
	private void checkLimits(UUID ownerId, long size) {
		if (size > limits.maxFileSize().toBytes()) {
			throw new InvalidUploadException("파일은 " + readable(limits.maxFileSize()) + " 이하여야 합니다.");
		}
		long used = repository.totalSizeOfOwner(ownerId);
		if (used + size > limits.quotaPerUser().toBytes()) {
			throw new UploadQuotaExceededException("한 사람이 올릴 수 있는 동영상은 모두 합쳐 "
					+ readable(limits.quotaPerUser()) + "까지입니다. 올린 동영상을 지우면 다시 올릴 수 있습니다.");
		}
		if (storage.usableSpace() - size < limits.minFreeDisk().toBytes()) {
			throw new StorageFullException("서버 저장 공간이 부족해 지금은 동영상을 올릴 수 없습니다.");
		}
	}

	/** 1024 단위로 나누어떨어지는 가장 큰 단위로 적는다 (500MB, 2GB). */
	public static String readable(DataSize size) {
		long bytes = size.toBytes();
		String[] units = { "B", "KB", "MB", "GB", "TB" };
		int unit = 0;
		while (unit < units.length - 1 && bytes >= 1024 && bytes % 1024 == 0) {
			bytes /= 1024;
			unit++;
		}
		return bytes + units[unit];
	}

	/** 운영자가 내린 Video는 Owner에게도 없는 것으로 보인다 */
	public Video get(UUID id) {
		return repository.findById(id).filter(v -> !v.isHidden()).orElseThrow(() -> new VideoNotFoundException(id));
	}

	/**
	 * 회원 탈퇴. 그 User의 Video를 모두 지운다(운영자가 내린 것도). Comment는 DB에서 함께 지워진다.
	 * 파일은 트랜잭션이 커밋된 뒤에 지운다. 탈퇴가 중간에 실패하면 파일은 그대로 남는다.
	 */
	public void deleteAllOwnedBy(UUID ownerId) {
		List<Video> videos = repository.findByOwnerId(ownerId);
		repository.deleteAll(videos);
		Runnable deleteFiles = () -> videos.forEach(v -> storage.deleteAll(v.getId(), v.getOriginalExtension()));
		if (TransactionSynchronizationManager.isSynchronizationActive()) {
			TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
				@Override
				public void afterCommit() {
					deleteFiles.run();
				}
			});
		}
		else {
			deleteFiles.run();
		}
	}

	/** 운영자 화면용. 운영자가 내린 것들 */
	public Page<Video> listHidden(Pageable pageable) {
		return repository.findByHiddenAtIsNotNull(pageable);
	}

	/** 운영자 화면용. 숨긴 Video도 찾는다 */
	public Optional<Video> findIncludingHidden(UUID id) {
		return repository.findById(id);
	}

	/**
	 * 운영자가 내린다. 파일은 지우지 않는다. HLS 파일은 주소를 아는 사람에게는 계속 열리지만
	 * 주소(무작위 ID)는 더 이상 어디에도 나오지 않는다.
	 */
	public void hide(UUID id) {
		Video video = repository.findById(id).orElseThrow(() -> new VideoNotFoundException(id));
		video.hide(Instant.now());
		repository.save(video);
	}

	/** Owner만 제목과 설명을 바꿀 수 있다. */
	public Video edit(UUID id, UUID userId, String rawTitle, String rawDescription) {
		Video video = ownedBy(id, userId);
		video.edit(validTitle(rawTitle), validDescription(rawDescription));
		return repository.save(video);
	}

	/**
	 * Owner만 지울 수 있다. 파일과 Comment도 함께 지워진다.
	 * 변환 중이었다면 워커가 점유를 잃고 변환을 멈추거나, 끝날 때 결과물을 버린다 (VideoProcessor).
	 */
	public void delete(UUID id, UUID userId) {
		Video video = ownedBy(id, userId);
		repository.delete(video);
		storage.deleteAll(id, video.getOriginalExtension());
	}

	private Video ownedBy(UUID id, UUID userId) {
		Video video = get(id);
		if (!video.isOwnedBy(userId)) {
			throw new NotOwnerException("본인이 올린 동영상만 수정하거나 삭제할 수 있습니다.");
		}
		return video;
	}

	/** 공개된 Video만, 최신순으로. viewerId(없으면 null)가 차단한 User의 Video는 빠진다. */
	public Page<Video> listPublished(int page, UUID viewerId) {
		return repository.findVisible(VideoStatus.PUBLISHED, viewerId, PageRequest.of(Math.max(page, 0), PAGE_SIZE));
	}

	/** Owner 본인이 보는 내 동영상. 변환 중·실패한 것까지, 최신순으로. 운영자가 내린 것은 빠진다 */
	public Page<Video> listOwnedBy(UUID ownerId, int page) {
		return repository.findByOwnerIdAndHiddenAtIsNullOrderByCreatedAtDesc(ownerId,
				PageRequest.of(Math.max(page, 0), PAGE_SIZE));
	}

	/** 그 User의 Channel에 보일 Video. 공개된 것만, 최신순으로 */
	public Page<Video> listPublishedBy(UUID ownerId, int page) {
		return repository.findByOwnerIdAndStatusAndHiddenAtIsNullOrderByCreatedAtDesc(ownerId, VideoStatus.PUBLISHED,
				PageRequest.of(Math.max(page, 0), PAGE_SIZE));
	}

	private static String validTitle(String rawTitle) {
		String title = rawTitle == null ? "" : rawTitle.strip();
		if (title.isEmpty()) {
			throw new InvalidUploadException("제목을 입력해 주세요.");
		}
		if (title.length() > Video.TITLE_MAX_LENGTH) {
			throw new InvalidUploadException("제목은 " + Video.TITLE_MAX_LENGTH + "자 이하여야 합니다.");
		}
		if (Profanity.contains(title)) {
			throw new InvalidUploadException(Profanity.MESSAGE);
		}
		return title;
	}

	private static String validDescription(String rawDescription) {
		String description = rawDescription == null || rawDescription.isBlank() ? null : rawDescription.strip();
		if (description != null && description.length() > Video.DESCRIPTION_MAX_LENGTH) {
			throw new InvalidUploadException("설명은 " + Video.DESCRIPTION_MAX_LENGTH + "자 이하여야 합니다.");
		}
		if (Profanity.contains(description)) {
			throw new InvalidUploadException(Profanity.MESSAGE);
		}
		return description;
	}

	private static String extensionOf(String filename) {
		if (filename == null) {
			return "";
		}
		int dot = filename.lastIndexOf('.');
		return dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
	}
}
