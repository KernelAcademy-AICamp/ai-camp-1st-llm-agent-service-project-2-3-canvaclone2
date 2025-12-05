import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { Plus } from 'lucide-react'

export default function AIBoardPage() {
  const navigate = useNavigate()
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  const [projects] = useState([]) // 실제로는 API에서 가져옴

  const handleNewProject = () => {
    // 새 프로젝트 생성 로직
    console.log('새 프로젝트 생성')
    // 실제로는 프로젝트 생성 페이지로 이동하거나 모달 열기
  }

  return (
    <div className="container mx-auto px-4 py-8">
      <div className="mb-8">
        <h1 className="text-3xl font-bold mb-2">{t('board.title')}</h1>
        <p className="text-gray-600">{t('board.subtitle')}</p>
      </div>

      {projects.length === 0 ? (
        <div className="flex items-center justify-center min-h-[400px]">
          <button
            onClick={handleNewProject}
            className="bg-white border-2 border-dashed rounded-lg p-12 hover:bg-gray-50 transition-colors cursor-pointer group"
          >
            <div className="flex flex-col items-center space-y-4">
              <div className="w-16 h-16 bg-blue-100 rounded-full flex items-center justify-center group-hover:bg-blue-200 transition-colors">
                <Plus className="w-8 h-8 text-blue-600" />
              </div>
              <h3 className="text-xl font-semibold">{t('board.new-project')}</h3>
              <p className="text-gray-500">{t('board.start')}</p>
            </div>
          </button>
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
          {projects.map((project) => (
            <div
              key={project.id}
              className="bg-white border rounded-lg p-6 hover:shadow-lg transition-shadow cursor-pointer"
            >
              <h3 className="text-lg font-semibold mb-2">{project.name}</h3>
              <p className="text-gray-500 text-sm">{project.description}</p>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
