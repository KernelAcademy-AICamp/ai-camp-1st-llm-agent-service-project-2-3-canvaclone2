import { useEffect, useState } from 'react'
import { useSearchParams, useNavigate } from 'react-router-dom'
import { CheckCircle } from 'lucide-react'
import { toast } from 'sonner'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import api from '../lib/api'
import { useAuthStore } from '../store/authStore'

export default function PaymentSuccessPage() {
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const [confirmed, setConfirmed] = useState(false)

  const paymentKey = searchParams.get('paymentKey')
  const orderId = searchParams.get('orderId')
  const amount = searchParams.get('amount')

  const confirmMutation = useMutation({
    mutationFn: async () => {
      const res = await api.post('/payments/confirm', {
        paymentKey,
        orderId,
        amount: parseInt(amount),
      })
      return res.data
    },
    onSuccess: () => {
      toast.success(t('toast.payment-completed'))
      queryClient.invalidateQueries(['user'])
      setConfirmed(true)
      setTimeout(() => {
        navigate('/credit-purchase')
      }, 2000)
    },
    onError: (error) => {
      toast.error(error.response?.data?.message || t('toast.payment-confirm-failed'))
    },
  })

  useEffect(() => {
    if (paymentKey && orderId && amount && isAuthenticated && !confirmed) {
      confirmMutation.mutate()
    }
  }, [paymentKey, orderId, amount, isAuthenticated, confirmed])

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="max-w-md mx-auto bg-white rounded-lg border p-8 text-center">
        <CheckCircle className="w-16 h-16 text-green-500 mx-auto mb-4" />
        <h2 className="text-2xl font-bold mb-2">{t('payment.success-title')}</h2>
        <p className="text-gray-600 mb-6">
          {t('payment.success-description')}
        </p>
        {confirmed ? (
          <p className="text-sm text-gray-500">{t('payment.redirecting')}</p>
        ) : (
          <p className="text-sm text-gray-500">{t('payment.confirming')}</p>
        )}
      </div>
    </div>
  )
}

