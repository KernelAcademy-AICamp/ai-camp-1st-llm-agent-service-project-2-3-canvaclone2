import axios from 'axios'

// 관리자 전용 API 클라이언트 (일반 API와 완전히 분리)
const adminApi = axios.create({
  baseURL: import.meta.env.VITE_API_URL || 'http://localhost:8080/api',
  headers: {
    'Content-Type': 'application/json',
  },
})

// 요청 인터셉터: 관리자 토큰을 헤더에 추가
adminApi.interceptors.request.use(
  (config) => {
    // 관리자 토큰만 사용 (일반 토큰과 분리)
    const adminToken = localStorage.getItem('admin-token')
    console.log('[AdminAPI] 요청:', config.method?.toUpperCase(), config.url, '토큰:', adminToken ? '있음' : '없음')
    if (adminToken) {
      config.headers.Authorization = `Bearer ${adminToken}`
    }
    return config
  },
  (error) => {
    console.error('[AdminAPI] 요청 에러:', error)
    return Promise.reject(error)
  }
)

// 응답 인터셉터: 401 에러 시 관리자 로그인 페이지로 리다이렉트
adminApi.interceptors.response.use(
  (response) => {
    console.log('[AdminAPI] 응답 성공:', response.config.method?.toUpperCase(), response.config.url, '상태:', response.status)
    return response
  },
  (error) => {
    console.error('[AdminAPI] 응답 에러:', error.config?.method?.toUpperCase(), error.config?.url, '상태:', error.response?.status, '메시지:', error.message)
    if (error.response?.status === 401) {
      console.log('[AdminAPI] 401 에러 - 관리자 로그인 페이지로 리다이렉트')
      // 관리자 토큰 삭제
      localStorage.removeItem('admin-token')
      localStorage.removeItem('admin-auth-storage')
      // 관리자 로그인 페이지로 리다이렉트
      if (window.location.pathname !== '/admin/login') {
        window.location.href = '/admin/login'
      }
    }
    return Promise.reject(error)
  }
)

export default adminApi

