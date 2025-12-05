import { X } from 'lucide-react'
import { useQuery } from '@tanstack/react-query'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import api from '../lib/api'

export default function HistoryDialog({ isOpen, onClose, onSelectImage, type }) {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  
  const { data: history } = useQuery({
    queryKey: ['upload-history', type],
    queryFn: async () => {
      // 실제로는 업로드 히스토리 API 호출
      const res = await api.get(`/files/history?type=${type}`)
      return res.data
    },
    enabled: isOpen,
  })

  if (!isOpen) return null

  return (
    <div className="fixed inset-0 bg-black bg-opacity-50 flex items-center justify-center z-50">
      <div className="bg-white rounded-lg max-w-2xl w-full mx-4 max-h-[80vh] overflow-y-auto">
        <div className="p-6">
          <div className="flex items-center justify-between mb-4">
            <h3 className="text-lg font-semibold">{t('component.history')}</h3>
            <button
              onClick={onClose}
              className="p-2 hover:bg-gray-100 rounded"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          {history && history.length > 0 ? (
            <div className="grid grid-cols-3 gap-4">
              {history.map((item) => (
                <div
                  key={item.id}
                  onClick={() => {
                    onSelectImage(item.url)
                    onClose()
                  }}
                  className="cursor-pointer group"
                >
                  <img
                    src={item.url}
                    alt="History"
                    className="w-full h-32 object-cover rounded group-hover:opacity-80 transition-opacity"
                  />
                </div>
              ))}
            </div>
          ) : (
            <div className="text-center py-8 text-gray-500">
              {t('component.no-history')}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}

