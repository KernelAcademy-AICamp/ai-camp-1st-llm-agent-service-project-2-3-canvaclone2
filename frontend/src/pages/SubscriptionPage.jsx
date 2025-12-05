import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Plus, Trash2, Edit, DollarSign } from 'lucide-react'
import { toast } from 'sonner'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { useNavigate } from 'react-router-dom'
import api from '../lib/api'

export default function SubscriptionPage() {
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const [showAddModal, setShowAddModal] = useState(false)
  const [newSubscription, setNewSubscription] = useState({
    serviceName: '',
    serviceType: '',
    monthlyPrice: 0,
  })

  const { data, isLoading } = useQuery({
    queryKey: ['subscriptions'],
    queryFn: async () => {
      const res = await api.get('/subscriptions')
      return res.data
    },
    enabled: isAuthenticated,
  })

  const addMutation = useMutation({
    mutationFn: async (subscription) => {
      const res = await api.post('/subscriptions', subscription)
      return res.data
    },
    onSuccess: () => {
      toast.success(t('toast.subscription-added'))
      queryClient.invalidateQueries(['subscriptions'])
      setShowAddModal(false)
      setNewSubscription({ serviceName: '', serviceType: '', monthlyPrice: 0 })
    },
    onError: (error) => {
      toast.error(error.response?.data?.message || t('toast.subscription-add-failed'))
    },
  })

  const deleteMutation = useMutation({
    mutationFn: async (id) => {
      await api.delete(`/subscriptions/${id}`)
    },
    onSuccess: () => {
      toast.success(t('toast.subscription-deleted'))
      queryClient.invalidateQueries(['subscriptions'])
    },
    onError: (error) => {
      toast.error(error.response?.data?.message || t('toast.subscription-delete-failed'))
    },
  })

  const handleAdd = () => {
    if (!newSubscription.serviceName || !newSubscription.monthlyPrice) {
      toast.error(t('subscription.name-price-required'))
      return
    }
    addMutation.mutate(newSubscription)
  }

  if (!isAuthenticated) {
    return (
      <div className="container mx-auto px-4 py-8">
        <h1 className="text-2xl font-bold mb-6">{t('subscription.title')}</h1>
        <div className="bg-white rounded-lg border p-12 text-center">
          <div className="mb-4">
            <DollarSign className="w-16 h-16 mx-auto text-gray-400" />
          </div>
          <h3 className="text-xl font-semibold mb-2">{t('subscription.start-title')}</h3>
          <p className="text-gray-500 mb-6">
            {t('subscription.start-description')}
          </p>
          <button
            onClick={() => navigate('/login')}
            className="bg-blue-600 text-white px-6 py-3 rounded-md hover:bg-blue-700"
          >
            {t('subscription.start-button')}
          </button>
        </div>
      </div>
    )
  }

  const monthlyTotal = data?.monthlyTotal || 0
  const yearlyTotal = data?.yearlyTotal || 0
  const monthlyTotalKRW = data?.monthlyTotalKRW || 0
  const yearlyTotalKRW = data?.yearlyTotalKRW || 0

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="mb-8">
        <div className="mb-6">
          <h1 className="text-3xl font-bold mb-2">{t('subscription.title')}</h1>
          <p className="text-gray-600">{t('subscription.subtitle')}</p>
        </div>
        
        <div className="grid grid-cols-1 md:grid-cols-2 gap-6 mb-8">
          <div className="bg-white rounded-lg border p-6">
            <h3 className="text-lg font-semibold mb-4">{t('subscription.monthly-total')}</h3>
            <div className="space-y-2">
              <div className="text-3xl font-bold">${monthlyTotal.toFixed(2)}</div>
              <div className="text-xl text-gray-600">₩{Math.round(monthlyTotalKRW).toLocaleString()}</div>
              <p className="text-sm text-gray-500">{t('subscription.monthly-expected')}</p>
            </div>
          </div>

          <div className="bg-white rounded-lg border p-6">
            <h3 className="text-lg font-semibold mb-4">{t('subscription.yearly-total')}</h3>
            <div className="space-y-2">
              <div className="text-3xl font-bold">${yearlyTotal.toFixed(2)}</div>
              <div className="text-xl text-gray-600">₩{Math.round(yearlyTotalKRW).toLocaleString()}</div>
              <p className="text-sm text-gray-500">{t('subscription.yearly-expected')}</p>
            </div>
          </div>
        </div>

        <div className="bg-white rounded-lg border p-6">
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-lg font-semibold">{t('subscription.list')}</h3>
            <button
              onClick={() => setShowAddModal(true)}
              className="flex items-center space-x-2 bg-blue-600 text-white px-4 py-2 rounded-md hover:bg-blue-700"
            >
              <Plus className="w-4 h-4" />
              <span>{t('subscription.add')}</span>
            </button>
          </div>

          {isLoading ? (
            <div className="text-center py-8 text-gray-500">{t('subscription.loading')}</div>
          ) : !data?.subscriptions || data.subscriptions.length === 0 ? (
            <div className="text-center py-8 text-gray-500">
              {t('subscription.empty')}
            </div>
          ) : (
            <div className="space-y-4">
              {data.subscriptions.map((subscription) => (
                <div
                  key={subscription.id}
                  className="flex items-center justify-between p-4 border rounded-lg hover:bg-gray-50"
                >
                  <div className="flex-1">
                    <div className="font-semibold">{subscription.serviceName}</div>
                    <div className="text-sm text-gray-500">{subscription.serviceType}</div>
                    <div className="text-sm text-gray-600 mt-1">
                      ${subscription.monthlyPrice?.toFixed(2)}{t('subscription.per-month')}
                    </div>
                  </div>
                  <div className="flex items-center space-x-2">
                    <span className={`px-3 py-1 rounded-full text-sm ${
                      subscription.status === 'active'
                        ? 'bg-green-100 text-green-700'
                        : 'bg-gray-100 text-gray-700'
                    }`}>
                      {subscription.status === 'active' ? t('subscription.active') : t('subscription.inactive')}
                    </span>
                    <button
                      onClick={() => deleteMutation.mutate(subscription.id)}
                      className="p-2 text-red-600 hover:bg-red-50 rounded"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* 구독 추가 모달 */}
      {showAddModal && (
        <div className="fixed inset-0 bg-black bg-opacity-50 flex items-center justify-center z-50">
          <div className="bg-white rounded-lg p-6 max-w-md w-full mx-4">
            <h3 className="text-xl font-bold mb-4">{t('subscription.add')}</h3>
            
            <div className="space-y-4">
              <div>
                <label className="block text-sm font-medium mb-1">{t('subscription.service-name')}</label>
                <input
                  type="text"
                  value={newSubscription.serviceName}
                  onChange={(e) => setNewSubscription({ ...newSubscription, serviceName: e.target.value })}
                  placeholder="예: ChatGPT, Midjourney"
                  className="w-full px-3 py-2 border rounded-md"
                />
              </div>

              <div>
                <label className="block text-sm font-medium mb-1">{t('subscription.service-type')}</label>
                <select
                  value={newSubscription.serviceType}
                  onChange={(e) => setNewSubscription({ ...newSubscription, serviceType: e.target.value })}
                  className="w-full px-3 py-2 border rounded-md"
                >
                  <option value="">{t('subscription.select-type')}</option>
                  <option value="AI Agent">AI Agent</option>
                  <option value="Image">Image</option>
                  <option value="Video">Video</option>
                  <option value="Voice/Lip-Sync">Voice/Lip-Sync</option>
                  <option value="Music">Music</option>
                  <option value="Edit">Edit</option>
                  <option value="Business">Business</option>
                </select>
              </div>

              <div>
                <label className="block text-sm font-medium mb-1">{t('subscription.monthly-price')}</label>
                <input
                  type="number"
                  value={newSubscription.monthlyPrice}
                  onChange={(e) => setNewSubscription({ ...newSubscription, monthlyPrice: parseFloat(e.target.value) || 0 })}
                  placeholder="0.00"
                  step="0.01"
                  className="w-full px-3 py-2 border rounded-md"
                />
              </div>
            </div>

            <div className="flex space-x-2 mt-6">
              <button
                onClick={() => setShowAddModal(false)}
                className="flex-1 px-4 py-2 border rounded-md hover:bg-gray-50"
              >
                {t('subscription.cancel')}
              </button>
              <button
                onClick={handleAdd}
                disabled={addMutation.isPending}
                className="flex-1 px-4 py-2 bg-blue-600 text-white rounded-md hover:bg-blue-700 disabled:opacity-50"
              >
                {addMutation.isPending ? t('subscription.adding') : t('subscription.add-button')}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
