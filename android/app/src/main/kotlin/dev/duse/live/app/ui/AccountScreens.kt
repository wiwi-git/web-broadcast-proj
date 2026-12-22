package dev.duse.live.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import dev.duse.live.app.Route
import dev.duse.live.app.Tab
import dev.duse.live.app.WebLinks
import dev.duse.live.controllers.AccountController
import dev.duse.live.controllers.BlockedUsersController
import dev.duse.live.controllers.FollowedChannelsController
import dev.duse.live.controllers.LoginController
import dev.duse.live.controllers.MyVideosController
import dev.duse.live.controllers.PushPermission
import dev.duse.live.controllers.SessionController
import dev.duse.live.controllers.SignUpController
import dev.duse.live.controllers.TimeText
import dev.duse.live.domain.Member
import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoStatus

/** 네 번째 탭. 로그인하지 않았으면 로그인 화면, 했으면 내 정보 */
@Composable
fun AccountRootScreen() {
    when (val state = LocalContainer.current.session.state) {
        SessionController.State.Checking -> Screen("내 정보", null) { LoadingView() }
        SessionController.State.SignedOut -> LoginScreen()
        is SessionController.State.SignedIn -> AccountScreen(state.member)
    }
}

/** 로그인. 방송하기 탭에서도 쓴다 */
@Composable
fun LoginScreen() {
    val container = LocalContainer.current
    val controller = retained { LoginController(container.session) }
    val act = rememberAct()
    val browse = rememberBrowser()
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        act { controller.submit() }
    }
    Screen("로그인", null) {
        FormColumn {
            AppTextField(
                controller.email, { controller.email = it }, "이메일", keyboard = KeyboardType.Email, ime = ImeAction.Next,
                autofill = ContentType.Username + ContentType.EmailAddress,
            )
            AppTextField(
                controller.password, { controller.password = it }, "비밀번호", keyboard = KeyboardType.Password,
                ime = ImeAction.Go, autofill = ContentType.Password, onIme = submit,
            )
            ErrorText(controller.errorMessage)
            WideButton(if (controller.isSubmitting) "로그인 중…" else "로그인", controller.canSubmit, onClick = submit)
            LinkText("비밀번호를 잊으셨나요?") { browse(container.links.forgotPassword) }
            LinkText("아직 회원이 아니신가요? 회원가입") { container.router.push(Route.SignUp) }
        }
    }
}

/** 회원가입. 가입하면 바로 로그인되고 이 화면은 닫힌다 (AppRoot) */
@Composable
fun SignUpScreen(close: () -> Unit) {
    val container = LocalContainer.current
    val controller = retained { SignUpController(container.session) }
    val act = rememberAct()
    val browse = rememberBrowser()
    Screen("회원가입", close) {
        FormColumn {
            AppTextField(
                controller.email, { controller.email = it }, "이메일", keyboard = KeyboardType.Email, ime = ImeAction.Next,
                isError = controller.emailError != null, autofill = ContentType.NewUsername + ContentType.EmailAddress,
            )
            FieldHint(controller.emailError, "로그인할 때 씁니다. 가입하면 인증 메일을 보냅니다. 다른 회원에게는 보이지 않습니다.")
            AppTextField(
                controller.password, { controller.password = it }, "비밀번호", keyboard = KeyboardType.Password,
                ime = ImeAction.Next, isError = controller.passwordError != null, autofill = ContentType.NewPassword,
            )
            AppTextField(
                controller.passwordConfirmation, { controller.passwordConfirmation = it }, "비밀번호 확인",
                keyboard = KeyboardType.Password, ime = ImeAction.Next, isError = controller.confirmationError != null,
                autofill = ContentType.NewPassword,
            )
            FieldHint(controller.passwordError ?: controller.confirmationError, "8~64자")
            // 아래에 약관 동의가 남아 있어 마지막 칸에서 제출하지 않고 키보드만 닫는다
            AppTextField(
                controller.nickname, { controller.nickname = it }, "닉네임", ime = ImeAction.Done,
                isError = controller.nicknameError != null,
            )
            FieldHint(controller.nicknameError, "방송과 댓글에 보이는 이름입니다. 다른 회원과 겹칠 수 없습니다. 2~20자")
            CheckRow("만 14세 이상이며 이용약관과 개인정보처리방침에 동의합니다. (필수)", controller.agreesToTerms) {
                controller.agreesToTerms = it
            }
            Row {
                LinkText("이용약관 보기") { browse(container.links.terms) }
                LinkText("개인정보처리방침 보기") { browse(container.links.privacy) }
            }
            ErrorText(controller.errorMessage)
            WideButton(if (controller.isSubmitting) "가입 중…" else "가입하기", controller.canSubmit) { act { controller.submit() } }
        }
    }
}

/** 내 정보와 그 아래 화면(비밀번호 변경, 탈퇴)이 같은 Controller를 쓴다 */
@Composable
private fun accountController(): AccountController {
    val container = LocalContainer.current
    return container.router.stack(Tab.ACCOUNT).first().retain("account") { AccountController(container.session) }
}

@Composable
private fun AccountScreen(member: Member) {
    val container = LocalContainer.current
    val router = container.router
    val controller = accountController()
    val act = rememberAct()
    var confirmsLogOut by remember { mutableStateOf(false) }
    Screen("내 정보", null) {
        FormColumn {
            SectionTitle("회원 정보")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(member.email, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                Text(
                    if (member.isEmailVerified) "인증됨" else "인증 전", fontWeight = FontWeight.Bold,
                    color = if (member.isEmailVerified) DuseColors.accent else DuseColors.danger,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            MutedText("닉네임 ${member.nickname}")
            Column {
                NavigationRow("내 채널") { router.push(Route.ChannelHome(member.nickname)) }
                NavigationRow("내 동영상") { router.push(Route.MyVideos) }
                NavigationRow("팔로우한 채널") { router.push(Route.FollowedChannels) }
                NavigationRow("차단한 회원") { router.push(Route.BlockedUsers) }
            }
            if (!member.isEmailVerified) {
                SectionTitle("이메일 인증")
                Text("인증하면 방송하고 동영상을 올리고 댓글을 쓸 수 있습니다. 메일이 없으면 스팸함도 확인해 주세요.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton("인증 메일 다시 받기", !controller.isSendingMail) { act { controller.resendVerificationMail() } }
                    SmallButton("인증했어요") { act { controller.checkVerification() } }
                }
                NoticeText(controller.verificationNotice)
            }
            PushSection()
            SectionTitle("계정")
            Column {
                NavigationRow("비밀번호 변경") { router.push(Route.ChangePassword) }
                NavigationRow("회원 탈퇴") { router.push(Route.Withdraw) }
                NavigationRow("로그아웃", danger = true) { confirmsLogOut = true }
            }
        }
    }
    if (confirmsLogOut) {
        ConfirmDialog("로그아웃할까요?", "로그아웃", onDismiss = { confirmsLogOut = false }) { act { controller.logOut() } }
    }
}

/** 이 기기의 방송 시작 알림 켜고 끄기. 기기 설정에서 꺼 두었으면 그 설정을 연다 */
@Composable
private fun PushSection() {
    val push = LocalContainer.current.push
    val act = rememberAct()
    if (!push.isAvailable) return
    SectionTitle("알림")
    if (push.permission == PushPermission.DENIED) {
        Text("기기 설정에서 Duse Live 알림이 꺼져 있습니다. 설정에서 알림을 허용하면 받을 수 있습니다.")
        SmallButton("알림 설정 열기") { push.openSettings() }
    } else {
        Row(
            Modifier.fillMaxWidth().toggleable(push.isOn, enabled = !push.isBusy, role = Role.Switch) { on -> act { push.turn(on) } },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("방송 시작 알림 받기", Modifier.weight(1f))
            Switch(push.isOn, onCheckedChange = null, enabled = !push.isBusy)
        }
    }
    MutedText("팔로우한 채널이 방송을 시작하면 이 기기로 알림을 보냅니다.")
}

@Composable
private fun NoticeText(notice: AccountController.Notice?) {
    if (notice != null) {
        Text(
            notice.text, color = if (notice.isError) DuseColors.danger else DuseColors.muted,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun ChangePasswordScreen(close: () -> Unit) {
    val controller = accountController()
    val act = rememberAct()
    val focus = LocalFocusManager.current
    val submit = {
        focus.clearFocus()
        act { controller.changePassword() }
    }
    Screen("비밀번호 변경", close) {
        FormColumn(
            bottom = {
                WideButton(
                    if (controller.isChangingPassword) "바꾸는 중…" else "비밀번호 바꾸기", controller.canChangePassword, onClick = submit,
                )
            },
        ) {
            AppTextField(
                controller.currentPassword, { controller.currentPassword = it }, "지금 비밀번호",
                keyboard = KeyboardType.Password, ime = ImeAction.Next, autofill = ContentType.Password,
            )
            AppTextField(
                controller.newPassword, { controller.newPassword = it }, "새 비밀번호", keyboard = KeyboardType.Password,
                ime = ImeAction.Next, isError = controller.newPasswordError != null, autofill = ContentType.NewPassword,
            )
            AppTextField(
                controller.newPasswordConfirmation, { controller.newPasswordConfirmation = it }, "새 비밀번호 확인",
                keyboard = KeyboardType.Password, ime = ImeAction.Done, isError = controller.newPasswordConfirmationError != null,
                autofill = ContentType.NewPassword, onIme = submit,
            )
            val error = controller.newPasswordError ?: controller.newPasswordConfirmationError
            if (error == null && controller.passwordNotice != null) {
                NoticeText(controller.passwordNotice)
            } else {
                FieldHint(error, "새 비밀번호는 8~64자")
            }
        }
    }
}

@Composable
fun WithdrawScreen(close: () -> Unit) {
    val container = LocalContainer.current
    val controller = accountController()
    val act = rememberAct()
    val browse = rememberBrowser()
    val focus = LocalFocusManager.current
    if (controller.hasWithdrawn) {
        // 계정이 없어졌으므로 내 정보로 돌아가지 않는다. 확인을 누르면 로그인 화면이 된다
        BackHandler { controller.finishWithdrawal() }
        Screen("회원 탈퇴", null) {
            MessageView("탈퇴했습니다", "계정과 기록을 모두 지웠습니다. 그동안 이용해 주셔서 감사합니다.", "확인") {
                controller.finishWithdrawal()
            }
        }
        return
    }
    val isAdmin = container.session.member?.isAdmin == true
    Screen("회원 탈퇴", close) {
        if (isAdmin) {
            MessageView("운영자 계정은 탈퇴할 수 없습니다", "먼저 운영자 역할을 해제해 주세요.")
            return@Screen
        }
        FormColumn(
            bottom = {
                WideButton(if (controller.isWithdrawing) "탈퇴하는 중…" else "탈퇴하기", controller.canWithdraw, danger = true) {
                    focus.clearFocus()
                    act { controller.withdraw() }
                }
            },
        ) {
            Text("탈퇴하면 아래 것들이 바로 지워지고 되돌릴 수 없습니다.", fontWeight = FontWeight.Bold)
            listOf(
                "계정(이메일, 닉네임). 같은 이메일로 다시 가입할 수는 있습니다",
                "올린 동영상과 영상 파일, 내 방송 기록",
                "내가 쓴 댓글, 그리고 내 동영상·방송에 다른 사람이 단 댓글",
                "보내거나 받은 후원 기록 (상대방의 후원 내역에서도 사라집니다)",
                "팔로우한 채널과 나를 팔로우한 기록, 차단한 회원 목록",
                "내가 한 신고, 등록한 유튜브 키",
                "모든 기기의 로그인",
            ).forEach { MutedText("• $it") }
            LinkText("개인정보처리방침 보기") { browse(container.links.privacy) }
            AppTextField(
                controller.withdrawPassword, { controller.withdrawPassword = it }, "비밀번호 확인",
                keyboard = KeyboardType.Password, ime = ImeAction.Done, autofill = ContentType.Password,
            )
            CheckRow("위 내용이 모두 지워지고 되돌릴 수 없다는 것을 확인했습니다.", controller.confirmsWithdrawal) {
                controller.confirmsWithdrawal = it
            }
            ErrorText(controller.withdrawError)
            MutedText("로그인할 수 없다면 ${WebLinks.CONTACT_EMAIL}로 요청해 주세요.")
        }
    }
}

@Composable
fun BlockedUsersScreen(close: () -> Unit) {
    val container = LocalContainer.current
    val controller = retained { BlockedUsersController(container.moderation, container.session) }
    val act = rememberAct()
    WhileVisible(controller) { controller.load() }
    Screen("차단한 회원", close) {
        LoadableView(controller.phase, retry = controller::load) { blocked ->
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    MutedText("차단한 회원의 방송·동영상·댓글은 보이지 않고, 그 회원은 내 방송과 동영상에 댓글을 쓸 수 없습니다.")
                    ErrorText(controller.error)
                }
                if (blocked.isEmpty()) item { Text("차단한 회원이 없습니다.") }
                items(blocked, key = { it.user.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(it.user.nickname, fontWeight = FontWeight.Bold)
                            MutedText("${TimeText.date(it.blockedAt)} 차단")
                        }
                        SmallButton("차단 해제", controller.unblockingId == null) { act { controller.unblock(it.user) } }
                    }
                }
            }
        }
    }
}

/** 팔로우한 채널. 누르면 그 채널, 방송 중이면 LIVE */
@Composable
fun FollowedChannelsScreen(close: () -> Unit) {
    val container = LocalContainer.current
    val controller = retained { FollowedChannelsController(container.channels, container.session) }
    val act = rememberAct()
    WhileVisible(controller) { controller.load() }
    Screen("팔로우한 채널", close) {
        LoadableView(controller.phase, retry = controller::load) { followed ->
            Refreshable(controller::load) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (followed.isEmpty()) item { MutedText("팔로우한 채널이 없습니다. 채널 화면에서 팔로우할 수 있습니다.") }
                    item { ErrorText(controller.error) }
                    items(followed, key = { it.channel.id }) {
                        Row(
                            Modifier.fillMaxWidth().clickable { container.router.push(Route.ChannelHome(it.channel.nickname)) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(it.channel.channelName, fontWeight = FontWeight.Bold)
                                MutedText("@${it.channel.nickname}")
                            }
                            if (it.isLive) Tag("LIVE")
                            SmallButton("팔로우 취소", controller.unfollowingId == null) { act { controller.unfollow(it.channel) } }
                        }
                    }
                }
            }
        }
    }
}

/** 내 동영상. 변환 중·실패한 것까지 최신순. 게시된 것만 눌러서 상세로 간다 */
@Composable
fun MyVideosScreen(close: () -> Unit) {
    val container = LocalContainer.current
    val controller = retained { MyVideosController(container.videos) }
    WhileVisible(controller) { controller.watch() }
    Screen("내 동영상", close) {
        LoadableView(controller.phase, retry = controller::load) { videos ->
            if (videos.isEmpty()) {
                MessageView("올린 동영상이 없습니다", "동영상 탭의 올리기 버튼으로 올릴 수 있습니다.")
                return@LoadableView
            }
            Refreshable(controller::load) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(videos, key = { it.id }) { MyVideoRow(it) { container.router.push(Route.VideoDetail(it.id)) } }
                }
            }
        }
    }
}

@Composable
private fun MyVideoRow(video: Video, onOpen: () -> Unit) {
    val (label, color) = video.status.label()
    Row(
        Modifier.fillMaxWidth().clickable(enabled = video.status == VideoStatus.PUBLISHED, onClick = onOpen).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(96.dp, 54.dp).clip(RoundedCornerShape(6.dp)).background(DuseColors.surface),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(video.thumbnailUrl, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            if (video.status == VideoStatus.PROCESSING) CircularProgressIndicator(Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(video.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
            Row {
                Text(label, color = color, style = MaterialTheme.typography.bodyMedium)
                MutedText(" · ${TimeText.relative(video.createdAt)}")
            }
        }
    }
}
