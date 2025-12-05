import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useAuthStore } from '../store/authStore'
import { useLanguageStore } from '../store/languageStore'
import { User, LogOut, Menu, X, Crown, HeadphonesIcon, Languages } from 'lucide-react'
import { useState, useEffect, useRef } from 'react'
import { translations } from '../locales/translations'

export default function Header() {
  const location = useLocation()
  const navigate = useNavigate()
  const { isAuthenticated, user, logout, setAuth } = useAuthStore()
  const { language, setLanguage } = useLanguageStore()
  const [showUserMenu, setShowUserMenu] = useState(false)
  const [showSidebar, setShowSidebar] = useState(false)
  const userButtonRef = useRef(null)
  const [menuPosition, setMenuPosition] = useState({ top: 0, right: 0 })

  const t = (key) => translations[language]?.[key] || key

  const navItems = [
    { path: '/bbanana', label: t('nav.ai-generation') },
    { path: '/ai-edit', label: t('nav.ai-edit') },
    { path: '/subscription-management', label: t('nav.subscription') },
    { path: '/creator-lounge', label: t('nav.creator-lounge') },
  ]

  // 프로필 아바타 텍스트 추출 (이름의 마지막 2글자)
  const getAvatarText = () => {
    if (user?.name) {
      const name = user.name
      return name.length >= 2 ? name.slice(-2) : name
    }
    return 'U'
  }

  return (
    <>
      <header className="border-b bg-white relative z-[100]">
        <div className="container mx-auto px-4">
          <div className="flex items-center justify-between h-16">
            {/* Hamburger Menu & Logo */}
            <div className="flex items-center space-x-4">
              {/* Hamburger Menu Button (Mobile) */}
              <button
                onClick={() => setShowSidebar(!showSidebar)}
                className="md:hidden p-2 rounded-md hover:bg-gray-100 transition-colors"
                aria-label="메뉴 열기"
              >
                <Menu className="w-6 h-6 text-gray-700" />
              </button>
              
              {/* Logo */}
              <Link to="/" className="flex items-center space-x-2">
                <img 
                  src="/shorts-creator-logo-text-only.svg" 
                  alt="Shorts Creator" 
                  className="h-7 w-auto"
                />
              </Link>
            </div>

            {/* Navigation (Desktop) */}
            <nav className="hidden md:flex items-center space-x-6">
              {navItems.map((item) => (
                <Link
                  key={item.path}
                  to={item.path}
                  className={`px-3 py-2 rounded-md text-sm font-medium transition-colors ${
                    location.pathname === item.path
                      ? 'text-blue-600 bg-blue-50'
                      : 'text-gray-700 hover:text-blue-600 hover:bg-gray-50'
                  }`}
                >
                  {item.label}
                </Link>
              ))}
            </nav>

          {/* Right side */}
          <div className="flex items-center space-x-4">
            <Link
              to="/credit-purchase"
              className="px-4 py-2 bg-white text-gray-900 rounded-md hover:bg-gray-50 transition-colors text-sm font-medium border border-gray-300"
            >
              {t('nav.price')}
            </Link>

            {/* User Menu */}
            <div className="relative">
              <button
                ref={userButtonRef}
                onClick={() => {
                  if (userButtonRef.current) {
                    const rect = userButtonRef.current.getBoundingClientRect()
                    setMenuPosition({
                      top: rect.bottom + 8,
                      right: window.innerWidth - rect.right
                    })
                  }
                  setShowUserMenu(!showUserMenu)
                }}
                className="w-10 h-10 rounded-full bg-green-500 flex items-center justify-center hover:bg-green-600 transition-colors text-white font-medium text-sm"
              >
                {isAuthenticated && user ? (
                  <span>{getAvatarText()}</span>
                ) : (
                  <User className="w-5 h-5" />
                )}
              </button>

              {showUserMenu && (
                <>
                  {/* Overlay */}
                  <div 
                    className="fixed inset-0 z-[999]"
                    onClick={() => setShowUserMenu(false)}
                  />
                  
                  {/* Profile Menu */}
                  <div 
                    className="fixed w-72 bg-white rounded-lg shadow-xl z-[1000] border border-gray-200 overflow-hidden"
                    style={{
                      top: `${menuPosition.top}px`,
                      right: `${menuPosition.right}px`
                    }}
                  >
                    {isAuthenticated ? (
                      <>
                        {/* User Info Section */}
                        <div className="p-4 border-b border-gray-200">
                          <div className="flex items-center space-x-3 mb-3">
                            <div className="w-12 h-12 rounded-full bg-green-500 flex items-center justify-center text-white font-medium text-sm">
                              {getAvatarText()}
                            </div>
                            <div className="flex-1">
                              <p className="text-sm font-bold text-gray-900">{user?.name || 'User'}</p>
                              <p className="text-xs text-gray-500">{user?.email || ''}</p>
                            </div>
                          </div>
                          
                          {/* Credits Button */}
                          <button className="w-full px-4 py-2.5 bg-gradient-to-r from-purple-500 to-pink-500 text-white rounded-lg hover:from-purple-600 hover:to-pink-600 transition-all flex items-center justify-center space-x-2 font-medium text-sm">
                            <svg className="w-4 h-4" fill="currentColor" viewBox="0 0 20 20">
                              <path d="M9.049 2.927c.3-.921 1.603-.921 1.902 0l1.07 3.292a1 1 0 00.95.69h3.462c.969 0 1.371 1.24.588 1.81l-2.8 2.034a1 1 0 00-.364 1.118l1.07 3.292c.3.921-.755 1.688-1.54 1.118l-2.8-2.034a1 1 0 00-1.175 0l-2.8 2.034c-.784.57-1.838-.197-1.539-1.118l1.07-3.292a1 1 0 00-.364-1.118L2.98 8.72c-.783-.57-.38-1.81.588-1.81h3.461a1 1 0 00.951-.69l1.07-3.292z" />
                            </svg>
                            <span>{user?.credits || 0} {t('profile.credits')}</span>
                          </button>
                        </div>

                        {/* Menu Items */}
                        <div className="py-1">
                          {/* Subscription */}
                          <button className="w-full text-left px-4 py-2.5 text-sm text-gray-700 hover:bg-gray-50 flex items-center justify-between">
                            <div className="flex items-center space-x-3">
                              <Crown className="w-4 h-4 text-gray-600" />
                              <span>{t('profile.subscription')}</span>
                            </div>
                            <span className="px-2 py-0.5 bg-gray-100 text-gray-600 rounded-full text-xs font-medium">
                              {user?.subscription || t('profile.free')}
                            </span>
                          </button>

                          {/* Account */}
                          <button className="w-full text-left px-4 py-2.5 text-sm text-gray-700 hover:bg-gray-50 flex items-center space-x-3">
                            <User className="w-4 h-4 text-gray-600" />
                            <span>{t('profile.account')}</span>
                          </button>

                          {/* Language */}
                          <button 
                            onClick={() => {
                              setLanguage(language === 'ko' ? 'en' : 'ko')
                            }}
                            className="w-full text-left px-4 py-2.5 text-sm text-gray-700 hover:bg-gray-50 flex items-center justify-between"
                          >
                            <div className="flex items-center space-x-3">
                              <Languages className="w-4 h-4 text-gray-600" />
                              <span>{t('profile.language')}</span>
                            </div>
                            <span className="text-xs text-gray-500">{language === 'ko' ? '한국어' : 'English'}</span>
                          </button>

                          {/* Customer Support */}
                          <button className="w-full text-left px-4 py-2.5 text-sm text-gray-700 hover:bg-gray-50 flex items-center space-x-3">
                            <HeadphonesIcon className="w-4 h-4 text-gray-600" />
                            <span>{t('profile.customer-support')}</span>
                          </button>

                          {/* Logout */}
                          <button
                            onClick={() => {
                              logout()
                              setShowUserMenu(false)
                              navigate('/login')
                            }}
                            className="w-full text-left px-4 py-2.5 text-sm text-red-600 hover:bg-red-50 flex items-center space-x-3 border-t border-gray-200 mt-1"
                          >
                            <LogOut className="w-4 h-4" />
                            <span>{t('profile.logout')}</span>
                          </button>
                        </div>
                      </>
                    ) : (
                      <>
                        <Link
                          to="/login"
                          className="block px-4 py-2 text-sm text-gray-700 hover:bg-gray-100"
                          onClick={() => setShowUserMenu(false)}
                        >
                          로그인
                        </Link>
                        <Link
                          to="/login"
                          className="block px-4 py-2 text-sm text-gray-700 hover:bg-gray-100"
                          onClick={() => setShowUserMenu(false)}
                        >
                          회원가입
                        </Link>
                      </>
                    )}
                  </div>
                </>
              )}
            </div>
          </div>
        </div>
      </div>
    </header>

    {/* Sidebar (Mobile) */}
    {showSidebar && (
      <>
        {/* Overlay */}
        <div 
          className="fixed inset-0 bg-black/50 z-[60] md:hidden"
          onClick={() => setShowSidebar(false)}
        />
        
        {/* Sidebar */}
        <aside className="fixed left-0 top-0 h-full w-64 bg-white z-[70] shadow-xl md:hidden">
          <div className="flex flex-col h-full">
            {/* Sidebar Header */}
            <div className="flex items-center justify-between p-4 border-b">
              <Link to="/" className="flex items-center space-x-2" onClick={() => setShowSidebar(false)}>
                <img 
                  src="/shorts-creator-logo-text-only.svg" 
                  alt="Shorts Creator" 
                  className="h-7 w-auto"
                />
              </Link>
              <button
                onClick={() => setShowSidebar(false)}
                className="p-2 rounded-md hover:bg-gray-100 transition-colors"
                aria-label="메뉴 닫기"
              >
                <X className="w-6 h-6 text-gray-700" />
              </button>
            </div>

            {/* Navigation Items */}
            <nav className="flex-1 p-4">
              {navItems.map((item) => (
                <Link
                  key={item.path}
                  to={item.path}
                  onClick={() => setShowSidebar(false)}
                  className={`block px-4 py-3 rounded-md text-sm font-medium transition-colors mb-2 ${
                    location.pathname === item.path
                      ? 'text-[#FFD900] bg-[#FFD900]/10'
                      : 'text-gray-700 hover:bg-gray-100'
                  }`}
                >
                  {item.label}
                </Link>
              ))}
            </nav>
          </div>
        </aside>
      </>
    )}
    </>
  )
}

