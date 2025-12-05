// Nano Banana 애플리케이션의 메인 라우팅 컴포넌트
// docs/ARCHITECTURE.md의 "Frontend (React/Vite)" 컴포넌트 구현
// React Router를 사용하여 SPA(Single Page Application) 라우팅 관리

import { Routes, Route } from 'react-router-dom'
import { useEffect } from 'react'
import { useAuthStore } from './store/authStore'
import Layout from './components/Layout'
import HomePage from './pages/HomePage'
import LoginPage from './pages/LoginPage'
import AIGenerationPage from './pages/AIGenerationPage'
import AIBoardPage from './pages/AIBoardPage'
import AIEditPage from './pages/AIEditPage'
import AIServicesPage from './pages/AIServicesPage'
import SubscriptionPage from './pages/SubscriptionPage'
import CreatorLoungePage from './pages/CreatorLoungePage'
import CreditPurchasePage from './pages/CreditPurchasePage'
import PaymentSuccessPage from './pages/PaymentSuccessPage'
import PaymentFailPage from './pages/PaymentFailPage'
import GoogleAuthSuccessPage from './pages/GoogleAuthSuccessPage'
import VideoUploadPage from './pages/VideoUploadPage'
import VideoListPage from './pages/VideoListPage'
import VideoPlayerPage from './pages/VideoPlayerPage'
import LinkListPage from './pages/LinkListPage'
import AboutPage from './pages/AboutPage'
import PrivacyPolicyPage from './pages/PrivacyPolicyPage'
import TermsOfServicePage from './pages/TermsOfServicePage'
import AdminPage from './pages/AdminPage'
import AdminLoginPage from './pages/AdminLoginPage'

/**
 * 애플리케이션 메인 컴포넌트
 *
 * React Router v6를 사용하여 선언적 라우팅 구현
 * 모든 페이지 컴포넌트들의 라우팅 설정을 중앙화하여 관리
 *
 * 라우팅 구조:
 * - 공개 라우트: /login, /payment/* (인증 불필요)
 * - 보호된 라우트: / 하위 모든 경로 (Layout 컴포넌트로 래핑)
 */
function App() {
  const { verifyToken, token } = useAuthStore()

  // 앱 시작 시 localStorage의 토큰이 있으면 백엔드에서 검증
  useEffect(() => {
    // localStorage에서 토큰 복원 후 검증
    const storedToken = localStorage.getItem('token')
    if (storedToken) {
      // authStore의 token이 아직 설정되지 않았으면 설정
      if (!token) {
        useAuthStore.setState({ token: storedToken })
      }
      // 백엔드에서 토큰 유효성 검증 및 사용자 정보 가져오기
      // 에러는 verifyToken 내부에서 처리되므로 여기서는 조용히 호출
      verifyToken().catch(() => {
        // 토큰 검증 실패는 정상적인 상황일 수 있으므로 조용히 처리
      })
    }
  }, []) // 최초 마운트 시 한 번만 실행

  return (
    <Routes>
      {/* 공개 라우트 - 인증 불필요 */}
      <Route path="/login" element={<LoginPage />} />
      <Route path="/auth/google/success" element={<GoogleAuthSuccessPage />} />
      <Route path="/payment/success" element={<PaymentSuccessPage />} />
      <Route path="/payment/fail" element={<PaymentFailPage />} />
      <Route path="/admin/login" element={<AdminLoginPage />} />
      <Route path="/admin" element={<AdminPage />} />

      {/* 보호된 라우트 - Layout 컴포넌트로 래핑 (헤더, 푸터, 인증 체크) */}
      <Route path="/" element={<Layout />}>
        {/* 홈 페이지 */}
        <Route index element={<HomePage />} />

        {/* AI 관련 페이지들 */}
        <Route path="bbanana" element={<AIGenerationPage />} />        {/* AI 이미지/비디오 생성 */}
        <Route path="ai-edit" element={<AIEditPage />} />             {/* AI 편집 */}
        <Route path="ai-board" element={<AIBoardPage />} />           {/* AI 작업 대시보드 */}
        <Route path="ai-services" element={<AIServicesPage />} />     {/* AI 서비스 목록 */}

        {/* 비즈니스 페이지들 */}
        <Route path="subscription-management" element={<SubscriptionPage />} />  {/* 구독 관리 */}
        <Route path="creator-lounge" element={<CreatorLoungePage />} />          {/* 크리에이터 라운지 */}
        <Route path="credit-purchase" element={<CreditPurchasePage />} />        {/* 크레딧 구매 */}

        {/* 동영상 관련 페이지들 */}
        {/* docs/동영상업다운시스템.md의 프론트엔드 인터페이스 구현 */}
        <Route path="videos" element={<VideoListPage />} />           {/* 동영상 목록 */}
        <Route path="videos/upload" element={<VideoUploadPage />} />  {/* 동영상 업로드 */}
        <Route path="videos/:id" element={<VideoPlayerPage />} />     {/* 동영상 플레이어 */}

        {/* 기타 페이지들 */}
        <Route path="link-list" element={<LinkListPage />} />         {/* 링크 목록 */}
        <Route path="about" element={<AboutPage />} />               {/* 회사 소개 */}
        <Route path="privacy-policy" element={<PrivacyPolicyPage />} />     {/* 개인정보 처리방침 */}
        <Route path="terms-of-service" element={<TermsOfServicePage />} />   {/* 이용약관 */}
      </Route>
    </Routes>
  )
}

export default App

