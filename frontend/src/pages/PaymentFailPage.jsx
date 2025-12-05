import { useSearchParams, useNavigate } from 'react-router-dom'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { XCircle } from 'lucide-react'

export default function PaymentFailPage() {
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const errorCode = searchParams.get('code')
  const errorMessage = searchParams.get('message')

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="max-w-md mx-auto bg-white rounded-lg border p-8 text-center">
        <XCircle className="w-16 h-16 text-red-500 mx-auto mb-4" />
        <h2 className="text-2xl font-bold mb-2">{t('payment.fail-title')}</h2>
        {errorMessage && (
          <p className="text-gray-600 mb-2">{errorMessage}</p>
        )}
        {errorCode && (
          <p className="text-sm text-gray-500 mb-6">{t('payment.error-code')} {errorCode}</p>
        )}
        <button
          onClick={() => navigate('/credit-purchase')}
          className="bg-blue-600 text-white px-6 py-2 rounded-md hover:bg-blue-700"
        >
          {t('payment.retry')}
        </button>
      </div>
    </div>
  )
}

