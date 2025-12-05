import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'

export default function TermsOfServicePage() {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key

  return (
    <div className="container mx-auto px-4 py-8">
      <h1 className="text-2xl font-bold mb-6">{t('terms.title')}</h1>
      <div className="bg-white rounded-lg border p-6">
        <p>{t('terms.content')}</p>
      </div>
    </div>
  )
}

