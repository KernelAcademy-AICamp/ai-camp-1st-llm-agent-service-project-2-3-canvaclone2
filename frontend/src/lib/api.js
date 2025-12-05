import axios from 'axios'

const api = axios.create({
  baseURL: import.meta.env.VITE_API_URL || 'http://localhost:8080/api',
  headers: {
    'Content-Type': 'application/json',
  },
})

// 요청 인터셉터: 매 요청 전에 토큰을 헤더에 추가
api.interceptors.request.use(
  // 첫 번째 인자: 요청이 전달되기 전에 호출되는 콜백 함수
  (config) => {
    // localStorage에서 토큰 값을 가져온다. 없으면 null을 반환한다.
    const token = localStorage.getItem('token')
    // 콘솔에 현재 요청 url과 토큰 보유 여부를 출력한다.
    // 삼항 연산자(token ? 'present' : 'missing')로 토큰 유무를 문자열로 표시
    console.log('[API] Request to', config.url, 'with token:', token ? 'present' : 'missing')
    // 토큰이 있으면 Authorization 헤더에 Bearer 토큰 형식으로 값을 할당한다.
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    // 설정이 수정된 config 객체를 반환. 반환된 config가 실제 axios 요청에 사용됨.
    return config
  },
  // 두 번째 인자: 요청 에러 발생 시 호출되는 콜백 함수
  (error) => {
    // 에러를 바로 reject해서 다음 catch 블록으로 전달한다.
    return Promise.reject(error)
  }
)

// 응답 인터셉터: 토큰 만료 처리
// 응답 인터셉터 설정 (response.use): 두 개의 콜백 함수 인자 (성공시/실패시)를 받음
api.interceptors.response.use(
  (response) => response, // 첫 번째 인자: 응답이 정상적으로 돌아올 때 호출되는 함수 (그대로 전달)
  (error) => { // 두 번째 인자: 응답이 에러(예외)일 때 호출되는 함수
    // 옵셔널 체이닝(.?)으로 error.response가 존재하고, 그 status가 401(Unauthorized)일 때 실행
    if (error.response?.status === 401) {
      // localStorage의 token과 persist 저장소 모두 정리
      localStorage.removeItem('token')
      localStorage.removeItem('auth-storage') // zustand persist 저장소도 정리
      window.location.href = '/' // 브라우저를 루트('/')로 강제 이동 (로그아웃 효과)
    }
    // Promise.reject(error): 에러를 다시 거부(Promise 체인에 전달).
    return Promise.reject(error)
  }
)

export default api

