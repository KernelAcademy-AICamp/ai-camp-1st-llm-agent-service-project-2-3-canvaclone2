import { useState } from 'react'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { Plus } from 'lucide-react'

const CATEGORIES = [
  {
    id: 'ai-agent',
    name: 'AI Agent',
    services: [
      { id: 'chatgpt', name: 'ChatGPT', icon: '🤖', requiresAuth: false },
      { id: 'perplexity', name: 'Perplexity', icon: '🔍', requiresAuth: false },
      { id: 'gemini', name: 'Gemini', icon: '✨', requiresAuth: false },
      { id: 'claude', name: 'Claude', icon: '🧠', requiresAuth: false },
      { id: 'grok', name: 'Grok', icon: '🚀', requiresAuth: false },
      { id: 'genspark', name: 'Genspark', icon: '📊', requiresAuth: false },
      { id: 'flowith', name: 'Flowith', icon: '🌊', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'image',
    name: 'Image',
    services: [
      { id: 'midjourney', name: 'Midjourney', icon: '🎨', requiresAuth: false },
      { id: 'nano-banana', name: 'Nano Banana', icon: '🍌', requiresAuth: false },
      { id: 'imagine-art', name: 'Imagine Art', icon: '🖼️', requiresAuth: false },
      { id: 'sora', name: 'Sora', icon: '🎬', requiresAuth: false },
      { id: 'flux', name: 'Flux', icon: '⚡', requiresAuth: false },
      { id: 'whisk', name: 'Whisk', icon: '🎭', requiresAuth: false },
      { id: 'dreamina', name: 'Dreamina', icon: '💭', requiresAuth: false },
      { id: 'qwen', name: 'Qwen', icon: '🌟', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'video',
    name: 'Video',
    services: [
      { id: 'sora-2', name: 'Sora 2', icon: '🎥', requiresAuth: false },
      { id: 'veo-3', name: 'VEO 3', icon: '📹', requiresAuth: false },
      { id: 'midjourney-video', name: 'Midjourney', icon: '🎬', requiresAuth: false },
      { id: 'hailuo', name: 'Hailuo', icon: '🌊', requiresAuth: false },
      { id: 'higgsfiled', name: 'Higgsfiled', icon: '⚛️', requiresAuth: false },
      { id: 'kling', name: 'Kling', icon: '🎞️', requiresAuth: false },
      { id: 'runway', name: 'Runway', icon: '🛣️', requiresAuth: false },
      { id: 'pika-labs', name: 'Pika Labs', icon: '📸', requiresAuth: false },
      { id: 'luma-ai', name: 'Luma AI', icon: '💡', requiresAuth: false },
      { id: 'topaz', name: 'Topaz', icon: '💎', requiresAuth: false },
      { id: 'freepik', name: 'Freepik', icon: '🆓', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'voice-lipsync',
    name: 'Voice/Lip-Sync',
    services: [
      { id: 'elevenlabs', name: 'Elevenlabs', icon: '🎤', requiresAuth: false },
      { id: 'perso', name: 'Perso', icon: '👤', requiresAuth: false },
      { id: 'supertone', name: 'Supertone', icon: '🎵', requiresAuth: false },
      { id: 'typecast', name: 'Typecast', icon: '⌨️', requiresAuth: false },
      { id: 'heygen', name: 'Heygen', icon: '👋', requiresAuth: false },
      { id: 'hedra', name: 'Hedra', icon: '🎭', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'vibe-coding',
    name: 'Vibe Coding',
    services: [
      { id: 'google-ai-studio', name: 'Google AI Studio', icon: '🔧', requiresAuth: false },
      { id: 'lovable', name: 'Lovable', icon: '💚', requiresAuth: false },
      { id: 'replit-ai', name: 'Replit AI', icon: '🔄', requiresAuth: false },
      { id: 'cursor', name: 'Cursor', icon: '🖱️', requiresAuth: false },
      { id: 'claude-coding', name: 'Claude', icon: '🧠', requiresAuth: false },
      { id: 'base44', name: 'Base44', icon: '🔢', requiresAuth: false },
      { id: 'bolt', name: 'Bolt', icon: '⚡', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'music',
    name: 'Music',
    services: [
      { id: 'suno-ai', name: 'Suno AI', icon: '🎵', requiresAuth: false },
      { id: 'udio', name: 'Udio', icon: '🎶', requiresAuth: false },
      { id: 'aiva', name: 'AIVA', icon: '🎹', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'edit',
    name: 'Edit',
    services: [
      { id: 'opus', name: 'opus', icon: '✂️', requiresAuth: false },
      { id: 'cutback', name: 'Cutback', icon: '🎬', requiresAuth: false },
      { id: 'capcut', name: 'Capcut', icon: '📱', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
  {
    id: 'business',
    name: 'Business',
    services: [
      { id: 'gamma', name: 'Gamma', icon: '📊', requiresAuth: false },
      { id: 'notebook-lm', name: 'Notebook LM', icon: '📓', requiresAuth: false },
      { id: 'login-required', nameKey: 'services.login-required', icon: '🔒', requiresAuth: true, disabled: true },
    ],
  },
]

export default function AIServicesPage() {
  const { isAuthenticated } = useAuthStore()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const [expandedCategories, setExpandedCategories] = useState(CATEGORIES.map(c => c.id))

  const toggleCategory = (categoryId) => {
    setExpandedCategories(prev =>
      prev.includes(categoryId)
        ? prev.filter(id => id !== categoryId)
        : [...prev, categoryId]
    )
  }

  const handleServiceClick = (service) => {
    if (service.disabled) {
      return
    }
    if (service.requiresAuth && !isAuthenticated) {
      // 로그인 페이지로 이동
      window.location.href = '/login'
      return
    }
    // 실제로는 해당 AI 서비스로 이동하거나 새 창에서 열기
    console.log('Service clicked:', service.name)
  }

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="space-y-6">
        {CATEGORIES.map((category) => (
          <div key={category.id} className="bg-white rounded-lg border p-6">
            <div className="flex items-center justify-between mb-4">
              <h2 className="text-xl font-semibold">{category.name}</h2>
              <button
                onClick={() => toggleCategory(category.id)}
                className="p-2 hover:bg-gray-100 rounded"
              >
                <span className={`transform transition-transform ${expandedCategories.includes(category.id) ? 'rotate-180' : ''}`}>
                  ▼
                </span>
              </button>
            </div>
            
            {expandedCategories.includes(category.id) && (
              <div className="grid grid-cols-2 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5 gap-4">
                {category.services.map((service) => (
                  <button
                    key={service.id}
                    onClick={() => handleServiceClick(service)}
                    disabled={service.disabled}
                    className={`p-4 border rounded-lg hover:bg-gray-50 transition-colors text-center ${
                      service.disabled ? 'opacity-50 cursor-not-allowed' : 'cursor-pointer'
                    }`}
                  >
                    <div className="text-3xl mb-2">{service.icon}</div>
                    <div className="text-sm font-medium">{service.nameKey ? t(service.nameKey) : service.name}</div>
                  </button>
                ))}
              </div>
            )}
          </div>
        ))}

        <button className="w-full py-4 border-2 border-dashed rounded-lg hover:bg-gray-50 flex items-center justify-center space-x-2">
          <Plus className="w-5 h-5" />
          <span>{t('services.add-category')}</span>
        </button>
      </div>
    </div>
  )
}
