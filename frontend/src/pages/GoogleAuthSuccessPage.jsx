import { useEffect } from 'react'
import { useSearchParams, useNavigate } from 'react-router-dom'
import { useAuthStore } from '../store/authStore'
import { toast } from 'sonner'
import { CheckCircle, Loader2 } from 'lucide-react'

export default function GoogleAuthSuccessPage() {
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const { setAuth } = useAuthStore()
  const token = searchParams.get('token')
  const email = searchParams.get('email')
  const name = searchParams.get('name')
  const credits = searchParams.get('credits')
  const id = searchParams.get('id')

  useEffect(() => {
    console.log('🟢 GoogleAuthSuccessPage - URL 파라미터:', { token: !!token, email, name, credits, id })
    
    if (token && email) {
      // 사용자 정보 설정
      const user = {
        id: id ? parseInt(id) : null,
        email: email,
        name: name || email.split('@')[0], // 이름이 없으면 이메일 앞부분 사용
        credits: credits ? parseInt(credits) : 0,
        subscription: 'Free' // 기본값
      }
      
      console.log('🟢 GoogleAuthSuccessPage - 사용자 정보 설정:', user)
      setAuth(user, token)
      toast.success('구글 로그인이 완료되었습니다.')
      
      // 원래 페이지로 복귀 또는 AI생성 페이지로 이동
      const from = sessionStorage.getItem('googleAuthRedirect') || '/bbanana'
      sessionStorage.removeItem('googleAuthRedirect')
      
      console.log('🟢 GoogleAuthSuccessPage - 리다이렉트:', from)
      
      // 약간의 지연 후 리디렉트 (토스트 메시지가 보이도록)
      setTimeout(() => {
        navigate(from, { replace: true })
      }, 500)
    } else {
      console.error('🔴 GoogleAuthSuccessPage - 로그인 정보 누락:', { token: !!token, email })
      toast.error('로그인 정보를 받아오지 못했습니다.')
      navigate('/login')
    }
  }, [token, email, name, credits, id, setAuth, navigate])

  return (
    <div className="min-h-screen flex items-center justify-center bg-gray-50">
      <div className="max-w-md w-full bg-white rounded-lg shadow-md p-8 text-center">
        <Loader2 className="w-16 h-16 mx-auto mb-4 animate-spin text-blue-600" />
        <h2 className="text-2xl font-bold mb-2">로그인 처리 중...</h2>
        <p className="text-gray-600">잠시만 기다려주세요.</p>
      </div>
    </div>
  )
}

