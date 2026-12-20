import { useEffect, useState } from 'react'
import { Link, NavLink, Route, Routes, useLocation } from 'react-router'
import VideoListPage from './pages/VideoListPage.tsx'
import UploadPage from './pages/UploadPage.tsx'
import VideoDetailPage from './pages/VideoDetailPage.tsx'
import LandingPage from './pages/LandingPage.tsx'
import LiveListPage from './pages/LiveListPage.tsx'
import LiveWatchPage from './pages/LiveWatchPage.tsx'
import BroadcastPage from './pages/BroadcastPage.tsx'
import LoginPage from './pages/LoginPage.tsx'
import SignUpPage from './pages/SignUpPage.tsx'
import DonatePage from './pages/DonatePage.tsx'
import { DonationFailPage, DonationSuccessPage } from './pages/DonationResultPage.tsx'
import DonationsPage from './pages/DonationsPage.tsx'
import CheckoutPage, { CheckoutFailPage, CheckoutSuccessPage } from './pages/CheckoutPage.tsx'
import AdminReportsPage from './pages/AdminReportsPage.tsx'
import AdminUsersPage from './pages/AdminUsersPage.tsx'
import AdminHiddenPage from './pages/AdminHiddenPage.tsx'
import AdminMailPage from './pages/AdminMailPage.tsx'
import TermsPage from './pages/TermsPage.tsx'
import AccountPage from './pages/AccountPage.tsx'
import ChannelPage from './pages/ChannelPage.tsx'
import VerifyEmailPage from './pages/VerifyEmailPage.tsx'
import { ForgotPasswordPage, ResetPasswordPage } from './pages/PasswordResetPages.tsx'
import VerifyBanner from './components/VerifyBanner.tsx'
import PrivacyPage from './pages/PrivacyPage.tsx'
import SiteFooter from './components/SiteFooter.tsx'
import RequireLogin from './auth/RequireLogin.tsx'
import { loginPath, useAuth } from './auth/useAuth.ts'
import { channelPath } from './api.ts'
import {
  CameraIcon,
  CloseIcon,
  DownloadIcon,
  HeartIcon,
  LiveIcon,
  LoginIcon,
  LogoutIcon,
  ShieldIcon,
  UploadIcon,
  UserIcon,
  VideoIcon,
} from './components/Icons.tsx'

/** 데스크톱 앱 다운로드 페이지. 운영 서버의 Caddy가 내준다 (deploy/download/) */
const APP_DOWNLOAD_URL = 'https://live.duse.dev/download/'

export default function App() {
  return (
    <>
      <header className="app-header">
        <nav className="nav">
          <Link to="/" className="logo">
            Duse Live
          </Link>
          <NavLink to="/live" className="nav-link" title="라이브">
            <LiveIcon />
            <span className="nav-label">라이브</span>
          </NavLink>
          <NavLink to="/videos" className="nav-link" title="동영상">
            <VideoIcon />
            <span className="nav-label">동영상</span>
          </NavLink>
        </nav>
        <HeaderActions />
      </header>
      <VerifyBanner />
      <main className="app-main">
        <Routes>
          <Route path="/" element={<LandingPage />} />
          <Route path="/live" element={<LiveListPage />} />
          <Route path="/live/:key" element={<LiveWatchPage />} />
          <Route
            path="/live/:id/donate"
            element={
              <RequireLogin>
                <DonatePage />
              </RequireLogin>
            }
          />
          <Route
            path="/donations"
            element={
              <RequireLogin>
                <DonationsPage />
              </RequireLogin>
            }
          />
          {/* 앱의 브라우저 결제 (ADR-0005). 로그인 없이 결제 토큰으로 결제한다 */}
          <Route path="/checkout" element={<CheckoutPage />} />
          <Route path="/checkout/success" element={<CheckoutSuccessPage />} />
          <Route path="/checkout/fail" element={<CheckoutFailPage />} />
          {/* 결제 서비스가 결제 인증을 마치고 돌려보내는 곳 */}
          <Route
            path="/donations/success"
            element={
              <RequireLogin>
                <DonationSuccessPage />
              </RequireLogin>
            }
          />
          <Route
            path="/donations/fail"
            element={
              <RequireLogin>
                <DonationFailPage />
              </RequireLogin>
            }
          />
          <Route
            path="/broadcast"
            element={
              <RequireLogin>
                <BroadcastPage />
              </RequireLogin>
            }
          />
          <Route path="/videos" element={<VideoListPage />} />
          <Route path="/videos/:id" element={<VideoDetailPage />} />
          <Route
            path="/upload"
            element={
              <RequireLogin>
                <UploadPage />
              </RequireLogin>
            }
          />
          <Route
            path="/admin/reports"
            element={
              <RequireLogin>
                <AdminReportsPage />
              </RequireLogin>
            }
          />
          <Route
            path="/admin/hidden"
            element={
              <RequireLogin>
                <AdminHiddenPage />
              </RequireLogin>
            }
          />
          <Route
            path="/admin/users"
            element={
              <RequireLogin>
                <AdminUsersPage />
              </RequireLogin>
            }
          />
          <Route
            path="/admin/mails"
            element={
              <RequireLogin>
                <AdminMailPage />
              </RequireLogin>
            }
          />
          <Route path="/account" element={<AccountPage />} />
          <Route path="/verify-email" element={<VerifyEmailPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />
          <Route path="/reset-password" element={<ResetPasswordPage />} />
          <Route path="/terms" element={<TermsPage />} />
          <Route path="/privacy" element={<PrivacyPage />} />
          <Route path="/login" element={<LoginPage />} />
          <Route path="/signup" element={<SignUpPage />} />
          {/* `/@닉네임`. 고정 경로가 먼저 맞춰지므로 남은 한 단계 주소만 여기로 온다 */}
          <Route path="/:handle" element={<ChannelPage />} />
          <Route path="*" element={<p className="notice">페이지를 찾을 수 없습니다.</p>} />
        </Routes>
      </main>
      <SiteFooter />
    </>
  )
}

/** 머리글 오른쪽. 로그인하지 않았으면 앱 다운로드와 로그인만, 로그인했으면 앱 다운로드·닉네임을 보인다 (방송하기·업로드는 닉네임 패널 안에 있다) */
function HeaderActions() {
  const { me, ready } = useAuth()
  const location = useLocation()
  if (!ready) return null

  const download = (
    <a href={APP_DOWNLOAD_URL} className="button download-button" title="앱 다운로드">
      <DownloadIcon />
      <span className="nav-label">앱 다운로드</span>
    </a>
  )

  if (!me) {
    // 로그인·회원가입 화면에서는 돌아갈 곳을 그대로 둔다
    const onAuthPage = location.pathname === '/login' || location.pathname === '/signup'
    return (
      <div className="header-actions">
        {download}
        <Link
          to={onAuthPage ? '/login' + location.search : loginPath(location.pathname)}
          className="button"
          title="로그인"
        >
          <LoginIcon />
          <span className="nav-label">로그인</span>
        </Link>
      </div>
    )
  }
  return (
    <div className="header-actions">
      {download}
      <AccountMenu nickname={me.nickname} admin={me.admin} />
    </div>
  )
}

/** 닉네임 버튼. 누르면 화면 오른쪽에서 방송하기·업로드·후원 내역·(운영자면 신고 관리)·로그아웃이 있는 패널이 열린다 */
function AccountMenu({ nickname, admin }: { nickname: string; admin: boolean }) {
  const { logOut } = useAuth()
  const location = useLocation()
  // 연 화면의 경로를 기억한다. 다른 화면으로 가면(후원 내역, 뒤로 가기) 저절로 닫힌다
  const [openedAt, setOpenedAt] = useState<string | null>(null)
  const open = openedAt === location.pathname
  const setOpen = (value: boolean) => setOpenedAt(value ? location.pathname : null)

  useEffect(() => {
    if (!open) return
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpenedAt(null)
    }
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  return (
    <>
      <button
        type="button"
        className="button account-button"
        title={nickname}
        aria-haspopup="dialog"
        aria-expanded={open}
        onClick={() => setOpen(true)}
      >
        <UserIcon />
        <span className="nav-label">{nickname}</span>
      </button>
      {open && (
        <div className="drawer-backdrop" onClick={() => setOpen(false)}>
          <aside
            className="drawer"
            role="dialog"
            aria-label="내 계정"
            onClick={(event) => event.stopPropagation()}
          >
            <div className="drawer-head">
              <span className="drawer-name">
                <UserIcon />
                <span>{nickname}</span>
              </span>
              <button type="button" className="drawer-close" title="닫기" onClick={() => setOpen(false)}>
                <CloseIcon />
              </button>
            </div>
            <nav className="drawer-menu">
              <Link to="/broadcast" className="drawer-item">
                <CameraIcon />
                방송하기
              </Link>
              <Link to="/upload" className="drawer-item">
                <UploadIcon />
                업로드
              </Link>
              <hr className="drawer-divider" />
              <Link to={channelPath(nickname)} className="drawer-item">
                <VideoIcon />
                내 채널
              </Link>
              <Link to="/account" className="drawer-item">
                <UserIcon />
                내 계정
              </Link>
              <Link to="/donations" className="drawer-item">
                <HeartIcon />
                후원 내역
              </Link>
              {admin && (
                <Link to="/admin/reports" className="drawer-item">
                  <ShieldIcon />
                  운영자
                </Link>
              )}
              <button
                type="button"
                className="drawer-item"
                onClick={() => {
                  setOpen(false)
                  logOut()
                }}
              >
                <LogoutIcon />
                로그아웃
              </button>
            </nav>
          </aside>
        </div>
      )}
    </>
  )
}
