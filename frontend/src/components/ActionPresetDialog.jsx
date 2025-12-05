import { X, Info } from 'lucide-react'
import { useState, useEffect } from 'react'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { PRESET_DESCRIPTIONS } from '../data/presetDescriptions'

const EXPRESSIONS = [
  { value: 'bright-smile', label: '밝은 미소' },
  { value: 'gentle-smile', label: '온화한 미소' },
  { value: 'neutral', label: '무표정' },
  { value: 'sad', label: '슬픔' },
  { value: 'surprised', label: '놀람' },
  { value: 'angry', label: '화남' },
  { value: 'annoyed', label: '짜증' },
  { value: 'excited', label: '흥분' },
  { value: 'worried', label: '걱정' },
]

const ACTIONS = [
  { value: 'walking', label: '걷기' },
  { value: 'running', label: '달리기' },
  { value: 'sitting', label: '앉기' },
  { value: 'jumping', label: '점프' },
  { value: 'phone', label: '핸드폰 보기' },
  { value: 'selfie', label: '셀카' },
  { value: 'laughing', label: '웃기' },
  { value: 'thinking', label: '생각하기' },
]

export default function ActionPresetDialog({ isOpen, onClose, onApply, initialPreset = null }) {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key

  const [expression, setExpression] = useState(initialPreset?.expression || null)
  const [action, setAction] = useState(initialPreset?.action || null)

  // initialPreset이 변경되면 상태 업데이트
  useEffect(() => {
    if (initialPreset) {
      setExpression(initialPreset.expression || null)
      setAction(initialPreset.action || null)
    }
  }, [initialPreset])

  if (!isOpen) return null

  const handleApply = () => {
    const preset = {
      expression,
      action,
    }
    onApply(preset)
    onClose()
  }

  return (
    <div className="fixed inset-0 bg-black/50 backdrop-blur-sm flex items-center justify-center z-50 p-4">
      <div className="bg-white rounded-2xl max-w-2xl w-full max-h-[90vh] overflow-y-auto shadow-2xl">
        <div className="p-6">
          <div className="flex items-center justify-between mb-6">
            <h3 className="text-xl font-bold">{t('preset.action-title')}</h3>
            <button
              onClick={onClose}
              className="p-2 hover:bg-gray-100 rounded-full transition-colors"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          <div className="space-y-6">
            {/* Expressions */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.expression')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    인물의 표정을 설정합니다. 감정과 분위기를 표현하는 데 사용됩니다
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {EXPRESSIONS.map((exp) => {
                  const description = PRESET_DESCRIPTIONS.action.expression[exp.value]
                  return (
                    <div key={exp.value} className="group relative">
                      <button
                        onClick={() => setExpression(expression === exp.value ? null : exp.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          expression === exp.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {exp.label}
                      </button>
                      {description && (
                        <div className="absolute left-0 top-full mt-1 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                          {description}
                        </div>
                      )}
                    </div>
                  )
                })}
              </div>
            </div>

            {/* Actions */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.action')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    인물의 동작과 자세를 설정합니다. 포즈와 행동을 표현하는 데 사용됩니다
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {ACTIONS.map((act) => {
                  const description = PRESET_DESCRIPTIONS.action.action[act.value]
                  return (
                    <div key={act.value} className="group relative">
                      <button
                        onClick={() => setAction(action === act.value ? null : act.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          action === act.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {act.label}
                      </button>
                      {description && (
                        <div className="absolute left-0 top-full mt-1 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                          {description}
                        </div>
                      )}
                    </div>
                  )
                })}
              </div>
            </div>
          </div>

          <div className="mt-6 pt-6 border-t flex justify-end gap-3">
            <button
              onClick={onClose}
              className="px-4 py-2 rounded-lg border border-gray-300 hover:bg-gray-50 transition-colors"
            >
              {t('common.cancel')}
            </button>
            <button
              onClick={handleApply}
              className="px-4 py-2 rounded-lg bg-[#FFD900] hover:bg-[#E6C200] text-black font-bold transition-colors"
            >
              {t('common.apply')}
            </button>
          </div>
        </div>
      </div>
    </div>
  )
}

