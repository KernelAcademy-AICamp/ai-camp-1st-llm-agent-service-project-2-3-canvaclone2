import { useEffect } from 'react'
import { useNavigate } from 'react-router-dom'

export default function HomePage() {
  const navigate = useNavigate()

  useEffect(() => {
    // 메인 페이지는 AI 생성 페이지로 리다이렉트
    navigate('/bbanana', { replace: true })
  }, [navigate])

  return null
}

