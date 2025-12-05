import { create } from 'zustand'
import { persist } from 'zustand/middleware'

export const useLanguageStore = create(
  persist(
    (set) => ({
      language: 'ko', // 'ko' or 'en'
      setLanguage: (lang) => set({ language: lang }),
      toggleLanguage: () => set((state) => ({ 
        language: state.language === 'ko' ? 'en' : 'ko' 
      })),
    }),
    {
      name: 'language-storage',
    }
  )
)

