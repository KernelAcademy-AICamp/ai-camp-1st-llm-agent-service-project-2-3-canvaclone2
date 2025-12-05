import { useState } from 'react'
import { Check, X } from 'lucide-react'
import { toast } from 'sonner'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { useNavigate } from 'react-router-dom'
import { useMutation } from '@tanstack/react-query'
import api from '../lib/api'

const CREDIT_PACKAGES = [
  {
    id: 'basic',
    name: '베이직 팩',
    price: 10.00,
    credits: 200,
    commercial: false,
    concurrent: 2,
    recommended: false,
  },
  {
    id: 'premium',
    name: '프리미엄 팩',
    price: 29.90,
    credits: 630,
    commercial: true,
    concurrent: 3,
    recommended: true,
  },
  {
    id: 'pro',
    name: '프로 팩',
    price: 49.90,
    credits: 1100,
    commercial: true,
    concurrent: 4,
    recommended: false,
  },
  {
    id: 'master',
    name: '마스터 팩',
    price: 99.90,
    credits: 2300,
    commercial: true,
    concurrent: 6,
    recommended: false,
  },
  {
    id: 'enterprise',
    name: '엔터프라이즈 팩',
    price: 199.90,
    credits: 5000,
    commercial: true,
    concurrent: 6,
    recommended: false,
  },
]

const IMAGE_MODELS = [
  'Nano Banana',
  'Seedream v4',
  'Midjourney v7',
  'Ideogram 3',
]

const VIDEO_MODELS = [
  'Sora 2 Pro (No watermark)',
  'Veo 3 (Fast/Quality)',
  'Wan 2.5',
  'Kling 2.5 Turbo',
  'Hailuo 02',
  'Seedance V1',
  'Midjourney HD',
]

export default function CreditPurchasePage() {
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const navigate = useNavigate()
  const [loadingPackage, setLoadingPackage] = useState(null)

  const purchaseMutation = useMutation({
    mutationFn: async (pkg) => {
      const amount = Math.round(pkg.price * 100) // 센트 단위로 변환
      const res = await api.post('/payments/create', {
        packageId: pkg.id,
        amount: amount,
        orderName: pkg.name,
        successUrl: `${window.location.origin}/payment/success`,
        failUrl: `${window.location.origin}/payment/fail`,
      })
      return res.data
    },
    onSuccess: (data) => {
      // 토스페이먼츠 결제 위젯 열기
      if (window.TossPayments) {
        const clientKey = import.meta.env.VITE_TOSS_CLIENT_KEY || 'test_ck_D4yKeq5bgrpKRd0wYb8xJ07jOoE1'
        const tossPayments = window.TossPayments(clientKey)
        
        const paymentData = data.paymentData || {}
        tossPayments.requestPayment('카드', {
          amount: paymentData.amount || data.amount,
          orderId: data.orderId,
          orderName: paymentData.orderName || data.orderName,
          customerName: paymentData.customerName || '고객',
          successUrl: paymentData.successUrl || `${window.location.origin}/payment/success`,
          failUrl: paymentData.failUrl || `${window.location.origin}/payment/fail`,
        })
      } else {
        toast.error(t('toast.toss-sdk-error'))
      }
    },
    onError: (error) => {
      toast.error(error.response?.data?.message || t('toast.payment-request-failed'))
    },
  })

  const handlePurchase = async (pkg) => {
    if (!isAuthenticated) {
      toast.error(t('toast.login-required'))
      navigate('/login')
      return
    }

    setLoadingPackage(pkg.id)
    try {
      await purchaseMutation.mutateAsync(pkg)
    } finally {
      setLoadingPackage(null)
    }
  }

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="mb-8">
        <h1 className="text-3xl font-bold mb-2">{t('credit.title')}</h1>
        <p className="text-gray-600">
          {t('credit.subtitle')}
        </p>
        <div className="mt-4 p-4 bg-yellow-50 border border-yellow-200 rounded-lg">
          <p className="text-sm text-yellow-800">
            <strong>{t('credit.event')}</strong> {t('credit.event-detail')}
          </p>
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6 mb-8">
        {CREDIT_PACKAGES.map((pkg) => (
          <div
            key={pkg.id}
            className={`bg-white rounded-lg border-2 p-6 relative ${
              pkg.recommended ? 'border-blue-500' : 'border-gray-200'
            }`}
          >
            {pkg.recommended && (
              <div className="absolute -top-3 left-4 bg-blue-500 text-white px-3 py-1 rounded-full text-sm">
                {t('credit.recommended')}
              </div>
            )}
            
            <div className="mb-4">
              <h3 className="text-xl font-semibold mb-2">{pkg.name}</h3>
              <div className="flex items-baseline space-x-2">
                <span className="text-2xl font-bold">${pkg.price.toFixed(2)}</span>
                <div className="text-gray-600">
                  <span className="text-lg font-semibold">{pkg.credits.toLocaleString()}</span>
                  <span className="text-sm ml-1">{t('credit.credits')}</span>
                </div>
              </div>
            </div>

            <div className="space-y-4 mb-6">
              <div className="text-sm text-gray-600">
                {t('credit.rechargeable')}
              </div>

              <div>
                <div className="text-sm font-medium mb-2">Image</div>
                <ul className="text-sm text-gray-600 space-y-1">
                  {IMAGE_MODELS.map((model) => (
                    <li key={model}>• {model}</li>
                  ))}
                </ul>
              </div>

              <div>
                <div className="text-sm font-medium mb-2">Video</div>
                <ul className="text-sm text-gray-600 space-y-1">
                  {VIDEO_MODELS.map((model) => (
                    <li key={model}>• {model}</li>
                  ))}
                </ul>
              </div>

              <div className="flex items-center space-x-2">
                {pkg.commercial ? (
                  <>
                    <Check className="w-5 h-5 text-green-500" />
                    <span className="text-sm">{t('credit.commercial-available')}</span>
                  </>
                ) : (
                  <>
                    <X className="w-5 h-5 text-red-500" />
                    <span className="text-sm">{t('credit.commercial-unavailable')}</span>
                  </>
                )}
              </div>

              <div>
                <div className="text-sm font-medium mb-1">{t('credit.concurrent')}</div>
                <div className="text-sm text-gray-600">• {pkg.concurrent}개</div>
              </div>
            </div>

            <button
              onClick={() => handlePurchase(pkg)}
              disabled={loadingPackage === pkg.id || purchaseMutation.isPending}
              className={`w-full py-3 rounded-md font-medium transition-colors ${
                pkg.recommended
                  ? 'bg-blue-600 text-white hover:bg-blue-700'
                  : 'bg-gray-100 text-gray-900 hover:bg-gray-200'
              } disabled:opacity-50 disabled:cursor-not-allowed`}
            >
              {loadingPackage === pkg.id ? t('credit.processing') : t('credit.purchase')}
            </button>
          </div>
        ))}
      </div>

      <div className="bg-white rounded-lg border p-6">
        <div className="flex items-center space-x-2 mb-4">
          <h3 className="text-lg font-semibold">{t('credit.guide-title')}</h3>
        </div>
        <ul className="space-y-2 text-gray-600">
          <li>{t('credit.guide-1')}</li>
          <li>{t('credit.guide-2')}</li>
          <li>{t('credit.guide-3')}</li>
        </ul>
      </div>
    </div>
  )
}
