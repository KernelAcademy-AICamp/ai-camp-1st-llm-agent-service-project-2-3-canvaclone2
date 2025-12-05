import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import api from '../lib/api'

export const useAuthStore = create(
  persist(
    (set, get) => ({
      user: null,
      token: null,
      isAuthenticated: false,
      isLoading: false,
      setAuth: (user, token) => {
        // localStorage에도 토큰 저장 (API 요청에서 사용)
        if (token) {
          localStorage.setItem('token', token)
        }
        set({ user, token, isAuthenticated: true })
      },
      logout: () => {
        localStorage.removeItem('token')
        localStorage.removeItem('auth-storage') // persist 저장소도 정리
        set({ user: null, token: null, isAuthenticated: false })
      },
      // 토큰 유효성 검증 및 사용자 정보 업데이트
      verifyToken: async () => {
        // localStorage에서 직접 토큰 읽기 (persist 복원 타이밍 문제 해결)
        const storedToken = localStorage.getItem('token')
        const { token } = get()
        
        // authStore의 token이 없으면 localStorage의 토큰으로 설정
        const tokenToUse = token || storedToken
        
        // 토큰이 없으면 검증 불필요
        if (!tokenToUse) {
          set({ isAuthenticated: false, user: null, token: null })
          return false
        }
        
        // authStore의 token이 없었으면 설정
        if (!token && storedToken) {
          set({ token: storedToken })
        }
        
        set({ isLoading: true })
        
        try {
          // 백엔드에서 토큰 유효성 검증 및 사용자 정보 조회
          const response = await api.get('/auth/me')
          
          if (response.data && response.data.user) {
            // 토큰이 유효하고 사용자 정보를 받아온 경우
            set({ 
              user: response.data.user, 
              token: tokenToUse, // 토큰도 확실히 설정
              isAuthenticated: true,
              isLoading: false 
            })
            return true
          } else {
            // 사용자 정보가 없는 경우
            set({ 
              user: null, 
              isAuthenticated: false,
              isLoading: false 
            })
            return false
          }
        } catch (error) {
          // 토큰이 유효하지 않거나 만료된 경우
          const status = error.response?.status
          const isServerError = status >= 500
          
          // 서버 에러(500)는 개발 환경에서만 경고, 프로덕션에서는 조용히 처리
          if (isServerError) {
            if (import.meta.env.DEV) {
              console.warn(
                `인증 서버 에러 (${status}):`,
                error.response?.data?.message || error.response?.statusText || error.message
              )
            }
          } else {
            // 클라이언트 에러(401, 403 등)는 기존대로 로그
            console.log('토큰 검증 실패:', status, error.response?.statusText)
          }
          
          // 401(Unauthorized) 또는 403(Forbidden)인 경우에만 토큰 삭제
          // 404(Not Found)는 엔드포인트 문제이므로 토큰을 유지
          if (status === 401 || status === 403) {
            // localStorage의 token과 persist 저장소 모두 정리
            localStorage.removeItem('token')
            set({ 
              user: null, 
              token: null, 
              isAuthenticated: false,
              isLoading: false 
            })
            // persist 저장소도 명시적으로 정리 (auth-storage 키 삭제)
            localStorage.removeItem('auth-storage')
          } else {
            // 404 등 다른 에러는 토큰을 유지하고 인증 상태만 false로 설정
            set({ 
              user: null, 
              isAuthenticated: false,
              isLoading: false 
            })
          }
          return false
        }
      },
    }),
    {
      name: 'auth-storage',
      // persist 설정: 토큰만 저장하고, 사용자 정보는 서버에서 가져옴
      partialize: (state) => ({ 
        token: state.token,
        // user와 isAuthenticated는 저장하지 않음 (서버에서 검증 후 설정)
      }),
    }
  )
)

