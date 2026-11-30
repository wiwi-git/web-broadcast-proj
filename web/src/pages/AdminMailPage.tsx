import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useLocation } from 'react-router'
import {
  ADMIN_MAIL_BODY_MAX_LENGTH,
  ADMIN_MAIL_SUBJECT_MAX_LENGTH,
  fetchAdminMails,
  fetchAdminUsers,
  previewAdminMail,
  sendAdminMail,
  type AdminMail,
  type AdminMailPage as MailHistory,
  type AdminMailPreview,
  type AdminUser,
  type MailAudience,
} from '../api.ts'
import AdminTabs from '../components/AdminTabs.tsx'
import ConfirmButton from '../components/ConfirmButton.tsx'
import { formatDate } from '../format.ts'

const AUDIENCES: { value: MailAudience; label: string }[] = [
  { value: 'ALL', label: '전체 회원' },
  { value: 'ACTIVE', label: '이용 중인 회원' },
  { value: 'SUSPENDED', label: '정지된 회원' },
  { value: 'SELECTED', label: '직접 고르기' },
]

const AUDIENCE_LABELS = Object.fromEntries(AUDIENCES.map((a) => [a.value, a.label])) as Record<MailAudience, string>

/** 회원 관리에서 "메일" 버튼으로 오면 그 회원을 골라 둔 채로 연다 */
interface LocationState {
  selected?: AdminUser[]
}

/**
 * 운영자가 회원에게 안내 메일을 보낸다. 어떤 대상을 고르든 이메일 인증을 마친 회원에게만 가고,
 * 24시간 동안 보낼 수 있는 통수(서버가 정한 한도)를 넘으면 보내지 않는다. 아래에 보낸 기록을 보여 준다.
 */
export default function AdminMailPage() {
  const location = useLocation()
  const initial = (location.state as LocationState | null)?.selected ?? []
  const [audience, setAudience] = useState<MailAudience>(initial.length > 0 ? 'SELECTED' : 'ALL')
  const [selected, setSelected] = useState<AdminUser[]>(initial)
  const [subject, setSubject] = useState('')
  const [body, setBody] = useState('')
  const [counted, setPreview] = useState<AdminMailPreview | null>(null)
  const [previewError, setPreviewError] = useState<string | null>(null)
  const [sending, setSending] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [history, setHistory] = useState<MailHistory | null>(null)
  const [historyPage, setHistoryPage] = useState(0)
  const [historyError, setHistoryError] = useState<string | null>(null)

  const selectedIds = selected.map((u) => u.id)
  const selectedKey = selectedIds.join(',')

  // 대상이 바뀌면 받을 회원 수와 남은 한도를 다시 센다. 직접 고르기인데 아무도 없으면 세지 않는다
  const waitingForPick = audience === 'SELECTED' && selectedKey === ''
  const preview = waitingForPick ? null : counted
  useEffect(() => {
    if (waitingForPick) return
    let cancelled = false
    previewAdminMail(audience, audience === 'SELECTED' ? selectedKey.split(',') : [])
      .then((found) => {
        if (cancelled) return
        setPreviewError(null)
        setPreview(found)
      })
      .catch((e: Error) => !cancelled && setPreviewError(e.message))
    return () => {
      cancelled = true
    }
  }, [audience, selectedKey, waitingForPick])

  const loadHistory = useCallback(() => {
    return fetchAdminMails(historyPage)
      .then((found) => {
        setHistoryError(null)
        setHistory(found)
        return found
      })
      .catch((e: Error) => {
        setHistoryError(e.message)
        return null
      })
  }, [historyPage])

  useEffect(() => {
    loadHistory()
  }, [loadHistory])

  // 보내는 중인 메일이 있으면 2초마다 진행 상황을 다시 읽는다
  const sendingNow = history?.items.some((m) => m.status === 'SENDING') ?? false
  useEffect(() => {
    if (!sendingNow) return
    const timer = setInterval(loadHistory, 2000)
    return () => clearInterval(timer)
  }, [sendingNow, loadHistory])

  const recipients = preview?.recipients ?? 0
  const overLimit = preview !== null && recipients > preview.remainingToday
  const canSend =
    !sending && subject.trim() !== '' && body.trim() !== '' && preview !== null && recipients > 0 && !overLimit

  async function send() {
    setSending(true)
    setError(null)
    setNotice(null)
    try {
      const mail = await sendAdminMail({
        audience,
        userIds: audience === 'SELECTED' ? selectedIds : [],
        subject: subject.trim(),
        body: body.trim(),
      })
      setNotice(`${mail.recipientCount}명에게 보내기 시작했습니다. 아래 기록에서 진행 상황을 볼 수 있습니다.`)
      setSubject('')
      setBody('')
      setHistoryPage(0)
      await loadHistory()
      // 한도가 줄었으니 다시 센다
      setPreview(await previewAdminMail(audience, audience === 'SELECTED' ? selectedIds : []))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setSending(false)
    }
  }

  return (
    <div className="admin-page">
      <AdminTabs />
      <form className="admin-mail-form" onSubmit={(e: FormEvent) => e.preventDefault()}>
        <div className="field">
          <span className="label">받는 사람</span>
          <div className="admin-filters" role="radiogroup" aria-label="받는 사람">
            {AUDIENCES.map((a) => (
              <button
                key={a.value}
                type="button"
                role="radio"
                aria-checked={audience === a.value}
                className={audience === a.value ? 'button small primary' : 'button small'}
                onClick={() => setAudience(a.value)}
              >
                {a.label}
              </button>
            ))}
          </div>
          {audience === 'SELECTED' && (
            <MemberPicker
              selected={selected}
              onAdd={(user) => setSelected((current) => [...current, user])}
              onRemove={(id) => setSelected((current) => current.filter((u) => u.id !== id))}
            />
          )}
          <PreviewLine preview={preview} error={previewError} waitingForPick={waitingForPick} />
        </div>

        <label className="field">
          <span className="label">제목</span>
          <input
            type="text"
            value={subject}
            maxLength={ADMIN_MAIL_SUBJECT_MAX_LENGTH}
            placeholder="예: 서버 점검 안내"
            required
            onChange={(e) => setSubject(e.target.value)}
          />
          <span className="hint">메일 제목 앞에 [Duse Live]가 붙습니다.</span>
        </label>

        <label className="field">
          <span className="label">내용</span>
          <textarea
            rows={10}
            value={body}
            maxLength={ADMIN_MAIL_BODY_MAX_LENGTH}
            onChange={(e) => setBody(e.target.value)}
          />
          <span className="hint counter">
            {body.length} / {ADMIN_MAIL_BODY_MAX_LENGTH}
          </span>
          <span className="hint">
            글자만 보냅니다. 끝에 운영자 서명과 서비스 주소가 붙습니다. 서비스 안내만 보내 주세요. 광고성 메일은 받는
            사람이 미리 동의해야 보낼 수 있습니다.
          </span>
        </label>

        {error && <p className="hint error">{error}</p>}
        {notice && <p className="hint">{notice}</p>}
        <div>
          <ConfirmButton
            className="button primary"
            disabled={!canSend}
            message={`${recipients}명에게 "${subject.trim()}" 메일을 보낼까요? 보낸 메일은 되돌릴 수 없습니다.`}
            confirmLabel="보내기"
            onConfirm={send}
          >
            {sending ? '보내는 중…' : '보내기'}
          </ConfirmButton>
        </div>
      </form>

      <h2 className="section-title">보낸 메일</h2>
      {historyError && <p className="notice error">{historyError}</p>}
      {!historyError && !history && <p className="notice">불러오는 중…</p>}
      {history && history.items.length === 0 && <p className="notice compact">아직 보낸 메일이 없습니다.</p>}
      {history && history.items.length > 0 && (
        <ul className="admin-users">
          {history.items.map((mail) => (
            <MailRow key={mail.id} mail={mail} />
          ))}
        </ul>
      )}
      {history && history.totalPages > 1 && (
        <nav className="pagination">
          <button className="button" disabled={historyPage === 0} onClick={() => setHistoryPage(historyPage - 1)}>
            이전
          </button>
          <span>
            {historyPage + 1} / {history.totalPages}
          </span>
          <button
            className="button"
            disabled={historyPage + 1 >= history.totalPages}
            onClick={() => setHistoryPage(historyPage + 1)}
          >
            다음
          </button>
        </nav>
      )}
    </div>
  )
}

function PreviewLine({
  preview,
  error,
  waitingForPick,
}: {
  preview: AdminMailPreview | null
  error: string | null
  waitingForPick: boolean
}) {
  if (waitingForPick) return <p className="hint">메일을 받을 회원을 검색해서 추가하세요.</p>
  if (error) return <p className="hint error">{error}</p>
  if (!preview) return <p className="hint">받는 사람을 세는 중…</p>
  const over = preview.recipients > preview.remainingToday
  return (
    <p className={over || preview.recipients === 0 ? 'hint error' : 'hint'}>
      받는 회원 {preview.recipients}명
      {preview.skippedUnverified > 0 && ` · 이메일 인증 전이라 빠지는 회원 ${preview.skippedUnverified}명`}
      {` · 24시간 동안 남은 한도 ${preview.remainingToday} / ${preview.dailyLimit}통`}
      {preview.recipients === 0 && ' · 받을 수 있는 회원이 없습니다'}
      {over && ' · 한도를 넘어 보낼 수 없습니다'}
    </p>
  )
}

/** 이메일이나 닉네임으로 회원을 찾아 받는 사람에 넣는다 */
function MemberPicker({
  selected,
  onAdd,
  onRemove,
}: {
  selected: AdminUser[]
  onAdd(user: AdminUser): void
  onRemove(id: string): void
}) {
  const [draft, setDraft] = useState('')
  const [found, setFound] = useState<AdminUser[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  // 바깥 메일 폼 안에 있으므로 Enter가 그 폼을 제출하지 않게 막는다
  async function search(event: { preventDefault(): void }) {
    event.preventDefault()
    try {
      setError(null)
      setFound((await fetchAdminUsers({ query: draft, page: 0 })).items)
    } catch (e) {
      setError((e as Error).message)
    }
  }

  const chosen = new Set(selected.map((u) => u.id))
  return (
    <div className="admin-mail-picker">
      {selected.length > 0 && (
        <ul className="admin-mail-chips" aria-label="고른 회원">
          {selected.map((user) => (
            <li key={user.id} className="admin-mail-chip">
              <span>{user.nickname}</span>
              {!user.emailVerified && <span className="meta">(인증 전)</span>}
              <button
                type="button"
                className="admin-mail-chip-remove"
                aria-label={`${user.nickname} 빼기`}
                onClick={() => onRemove(user.id)}
              >
                ×
              </button>
            </li>
          ))}
        </ul>
      )}
      <div className="admin-search" role="search">
        <input
          className="text-input"
          type="search"
          placeholder="이메일이나 닉네임"
          aria-label="받을 회원 검색"
          value={draft}
          onChange={(e) => setDraft(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === 'Enter') search(e)
          }}
        />
        <button type="button" className="button" onClick={search}>
          검색
        </button>
      </div>
      {error && <p className="hint error">{error}</p>}
      {found && found.length === 0 && <p className="hint">찾는 회원이 없습니다.</p>}
      {found && found.length > 0 && (
        <ul className="admin-users">
          {found.map((user) => (
            <li key={user.id} className="admin-user">
              <div className="admin-user-info">
                <span className="comment-author">{user.nickname}</span>
                <span className="meta">{user.email}</span>
                {user.suspended && <span className="badge danger inline">정지됨</span>}
                {!user.emailVerified && <span className="badge inline">인증 전</span>}
              </div>
              <button
                type="button"
                className="button small"
                disabled={chosen.has(user.id)}
                onClick={() => onAdd(user)}
              >
                {chosen.has(user.id) ? '추가됨' : '추가'}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

function MailRow({ mail }: { mail: AdminMail }) {
  return (
    <li className="admin-user admin-mail-row">
      <div className="admin-user-info">
        <span className="comment-author">{mail.subject}</span>
        <span className="badge inline">{AUDIENCE_LABELS[mail.audience]}</span>
        {mail.status === 'SENDING' ? (
          <span className="badge inline">
            보내는 중 {mail.sentCount + mail.failedCount} / {mail.recipientCount}
          </span>
        ) : (
          <span className="meta">
            {mail.sentCount}통 보냄
            {mail.failedCount > 0 && ` · ${mail.failedCount}통 실패`}
          </span>
        )}
        <p className="meta admin-user-dates">
          {formatDate(mail.createdAt)} · 받는 회원 {mail.recipientCount}명
          {mail.skippedUnverified > 0 && ` · 인증 전 ${mail.skippedUnverified}명 제외`}
        </p>
        <details className="admin-mail-body">
          <summary>내용 보기</summary>
          <p>{mail.body}</p>
        </details>
      </div>
    </li>
  )
}
