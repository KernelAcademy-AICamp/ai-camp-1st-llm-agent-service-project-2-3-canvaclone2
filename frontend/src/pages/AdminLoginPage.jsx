import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAdminAuthStore } from '../store/adminAuthStore'
import adminApi from '../lib/adminApi'

export default function AdminLoginPage() {
  const navigate = useNavigate()
  const { setAuth } = useAdminAuthStore()
  const [formData, setFormData] = useState({
    email: 'admin@admin.com',
    password: 'password123',
  })
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)

  const handleSubmit = async (e) => {
    e.preventDefault()
    setError('')
    setLoading(true)
    
    try {
      console.log('관리자 로그인 시도:', formData)
      const res = await adminApi.post('/admin/login', formData)
      console.log('로그인 응답:', res.data)
      
      // 관리자 권한 확인
      if (res.data.user && res.data.user.role !== 'ADMIN') {
        setError('관리자 권한이 없습니다.')
        setLoading(false)
        return
      }
      
      if (res.data.user && res.data.token) {
        setAuth(res.data.user, res.data.token)
        navigate('/admin')
      } else {
        setError('로그인 응답이 올바르지 않습니다.')
        setLoading(false)
      }
    } catch (error) {
      console.error('로그인 에러:', error)
      console.error('에러 응답:', error.response)
      
      let errorMessage = '로그인에 실패했습니다.'
      
      if (error.response) {
        // 서버에서 응답을 받았지만 에러 상태 코드
        const status = error.response.status
        const data = error.response.data
        
        if (status === 401) {
          errorMessage = data?.message || '이메일 또는 비밀번호가 올바르지 않습니다.'
        } else if (status === 403) {
          errorMessage = '관리자 권한이 없습니다.'
        } else if (status === 500) {
          errorMessage = '서버 오류가 발생했습니다. 잠시 후 다시 시도해주세요.'
        } else {
          errorMessage = data?.message || `서버 오류 (${status})`
        }
      } else if (error.request) {
        // 요청은 보냈지만 응답을 받지 못함
        errorMessage = '서버에 연결할 수 없습니다. 백엔드 서버가 실행 중인지 확인해주세요.'
      } else {
        // 요청 설정 중 오류 발생
        errorMessage = error.message || '로그인 요청 중 오류가 발생했습니다.'
      }
      
      setError(errorMessage)
      setLoading(false)
    }
  }

  return (
    <div className="min-h-screen flex items-center justify-center bg-gray-900">
      <div className="max-w-md w-full bg-gray-800 rounded-lg shadow-xl p-8">
        <div className="text-center mb-8">
          <h1 className="text-3xl font-bold text-white mb-2">관리자 로그인</h1>
          <p className="text-gray-400">관리자 전용 로그인 페이지</p>
        </div>
        
        {error && (
          <div className="mb-4 p-3 bg-red-900 border border-red-700 text-red-200 rounded-md text-sm">
            {error}
          </div>
        )}
        
        <form onSubmit={handleSubmit} className="space-y-6">
          <div>
            <label className="block text-sm font-medium text-gray-300 mb-2">
              이메일
            </label>
            <input
              type="email"
              value={formData.email}
              onChange={(e) => setFormData({ ...formData, email: e.target.value })}
              className="w-full px-4 py-3 bg-gray-700 border border-gray-600 rounded-md text-white placeholder-gray-400 focus:outline-none focus:ring-2 focus:ring-yellow-500"
              placeholder="admin@admin.com"
              required
              disabled={loading}
            />
          </div>
          
          <div>
            <label className="block text-sm font-medium text-gray-300 mb-2">
              비밀번호
            </label>
            <input
              type="password"
              value={formData.password}
              onChange={(e) => setFormData({ ...formData, password: e.target.value })}
              className="w-full px-4 py-3 bg-gray-700 border border-gray-600 rounded-md text-white placeholder-gray-400 focus:outline-none focus:ring-2 focus:ring-yellow-500"
              placeholder="비밀번호를 입력하세요"
              required
              disabled={loading}
            />
          </div>
          
          <button
            type="submit"
            disabled={loading}
            className="w-full bg-yellow-600 text-white py-3 rounded-md hover:bg-yellow-700 transition-colors font-medium disabled:opacity-50 disabled:cursor-not-allowed"
          >
            {loading ? '로그인 중...' : '로그인'}
          </button>
        </form>
        
        <div className="mt-6 text-center">
          <p className="text-sm text-gray-400">
            일반 사용자는{' '}
            <a href="/login" className="text-yellow-500 hover:text-yellow-400">
              메인 로그인 페이지
            </a>
            를 이용해주세요.
          </p>
        </div>
      </div>
    </div>
  )
}

