import { Link } from 'react-router-dom'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'

export default function Footer() {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key

  return (
    <footer className="border-t bg-gray-50 mt-auto">
      <div className="container mx-auto px-4 py-8">
        <div className="flex flex-col md:flex-row justify-between items-center">
          <div className="flex items-center space-x-4 mb-4 md:mb-0">
            <img 
              src="/shorts-creator-logo-text-only.svg" 
              alt="Shorts Creator" 
              className="h-5 w-auto opacity-80"
            />
            <div className="flex space-x-4 text-sm">
              <Link to="/about" className="text-gray-600 hover:text-gray-900">
                {t('footer.about')}
              </Link>
              <Link to="/privacy-policy" className="text-gray-600 hover:text-gray-900">
                {t('footer.privacy')}
              </Link>
              <Link to="/terms-of-service" className="text-gray-600 hover:text-gray-900">
                {t('footer.terms')}
              </Link>
            </div>
          </div>
          <p className="text-sm text-gray-500">
            {t('footer.copyright')}
          </p>
        </div>
      </div>
    </footer>
  )
}

