import { create } from 'zustand'
import { persist } from 'zustand/middleware'
import adminApi from '../lib/adminApi'

export const useAdminAuthStore = create(
  persist(
    (set, get) => ({
      user: null,
      token: null,
      isAuthenticated: false,
      isLoading: false,
      setAuth: (user, token) => {
        // localStorage에도 관리자 토큰 저장 (별도 키 사용)
        if (token) {
          localStorage.setItem('admin-token', token)
        }
        set({ user, token, isAuthenticated: true })
      },
      logout: () => {
        localStorage.removeItem('admin-token')
        localStorage.removeItem('admin-auth-storage') // persist 저장소도 정리
        set({ user: null, token: null, isAuthenticated: false })
      },
      // 토큰 유효성 검증 및 사용자 정보 업데이트
      verifyToken: async () => {
        // localStorage에서 직접 관리자 토큰 읽기
        const storedToken = localStorage.getItem('admin-token')
        const { token } = get()
        
        // adminAuthStore의 token이 없으면 localStorage의 토큰으로 설정
        const tokenToUse = token || storedToken
        
        // 토큰이 없으면 검증 불필요
        if (!tokenToUse) {
          set({ isAuthenticated: false, user: null, token: null })
          return false
        }
        
        // adminAuthStore의 token이 없었으면 설정
        if (!token && storedToken) {
          set({ token: storedToken })
        }
        
        set({ isLoading: true })
        
        try {
          // 백엔드에서 관리자 토큰 유효성 검증 및 사용자 정보 조회
          const response = await adminApi.get('/admin/me')
          
          if (response.data && response.data.user) {
            // 관리자 권한 확인
            if (response.data.user.role !== 'ADMIN') {
              // 관리자 권한이 없으면 로그아웃
              localStorage.removeItem('admin-token')
              set({ 
                user: null, 
                token: null,
                isAuthenticated: false,
                isLoading: false 
              })
              return false
            }
            
            // 토큰이 유효하고 관리자 권한이 있는 경우
            set({ 
              user: response.data.user, 
              token: tokenToUse,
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
          
          // 401(Unauthorized) 또는 403(Forbidden)인 경우에만 토큰 삭제
          if (status === 401 || status === 403) {
            localStorage.removeItem('admin-token')
            set({ 
              user: null, 
              token: null, 
              isAuthenticated: false,
              isLoading: false 
            })
            localStorage.removeItem('admin-auth-storage')
          } else {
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
      name: 'admin-auth-storage',
      // persist 설정: 토큰만 저장하고, 사용자 정보는 서버에서 가져옴
      partialize: (state) => ({ 
        token: state.token,
      }),
    }
  )
)

