import { X, Info } from 'lucide-react'
import { useState, useEffect } from 'react'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { PRESET_DESCRIPTIONS } from '../data/presetDescriptions'

const DIRECTIONS = [
  { id: 'nw', label: '↖', name: '좌상' },
  { id: 'n', label: '↑', name: '상' },
  { id: 'ne', label: '↗', name: '우상' },
  { id: 'w', label: '←', name: '좌' },
  { id: 'center', label: '👤', name: '정면' },
  { id: 'e', label: '→', name: '우' },
  { id: 'sw', label: '↙', name: '좌하' },
  { id: 's', label: '↓', name: '하' },
  { id: 'se', label: '↘', name: '우하' },
]

const DIRECTION_LABELS = {
  back: '후면',
  right: '우측',
  front: '정면',
  left: '좌측',
}

const FOCAL_LENGTHS = [
  { value: '8mm', label: '8mm' },
  { value: '18mm', label: '18mm' },
  { value: '24mm', label: '24mm' },
  { value: '35mm', label: '35mm' },
  { value: '50mm', label: '50mm' },
  { value: '85mm', label: '85mm' },
  { value: '135mm', label: '135mm' },
  { value: '200mm', label: '200mm' },
]

const ANGLES = [
  { value: 'fisheye', label: '버즈아이' },
  { value: 'overhead', label: '오버헤드' },
  { value: 'high', label: '하이앵글' },
  { value: 'eye-level', label: '아이레벨' },
  { value: 'low', label: '로우앵글' },
  { value: 'worms-eye', label: '웜즈아이' },
]

const SHOT_SIZES = [
  { value: 'long-shot', label: '롱샷' },
  { value: 'full-shot', label: '풀샷' },
  { value: 'knee-shot', label: '니샷' },
  { value: 'medium-shot', label: '미디엄샷' },
  { value: 'bust-shot', label: '바스트샷' },
  { value: 'close-up', label: '클로즈업' },
  { value: '2x-close-up', label: '2x 클로즈업' },
  { value: 'macro', label: '매크로' },
]

export default function CameraPresetDialog({ isOpen, onClose, onApply, initialPreset = null }) {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key

  const [direction, setDirection] = useState(initialPreset?.direction || null)
  const [directionLabel, setDirectionLabel] = useState(initialPreset?.direction || null)
  const [focalLength, setFocalLength] = useState(initialPreset?.focalLength || null)
  const [angle, setAngle] = useState(initialPreset?.angle || null)
  const [shotSize, setShotSize] = useState(initialPreset?.shotSize || null)

  // initialPreset이 변경되면 상태 업데이트
  useEffect(() => {
    if (initialPreset) {
      setDirection(initialPreset.direction || null)
      setDirectionLabel(initialPreset.direction || null)
      setFocalLength(initialPreset.focalLength || null)
      setAngle(initialPreset.angle || null)
      setShotSize(initialPreset.shotSize || null)
    }
  }, [initialPreset])

  if (!isOpen) return null

  const handleDirectionClick = (dir) => {
    if (direction === dir.id) {
      setDirection(null)
      setDirectionLabel(null)
    } else {
      setDirection(dir.id)
      setDirectionLabel(dir.name)
    }
  }

  const handleApply = () => {
    const preset = {
      direction: direction ? directionLabel : null,
      focalLength,
      angle,
      shotSize,
    }
    onApply(preset)
    onClose()
  }

  return (
    <div className="fixed inset-0 bg-black/50 backdrop-blur-sm flex items-center justify-center z-50 p-4">
      <div className="bg-white rounded-2xl max-w-2xl w-full max-h-[90vh] overflow-y-auto shadow-2xl">
        <div className="p-6">
          <div className="flex items-center justify-between mb-6">
            <h3 className="text-xl font-bold">{t('preset.camera-title')}</h3>
            <button
              onClick={onClose}
              className="p-2 hover:bg-gray-100 rounded-full transition-colors"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          <div className="space-y-6">
            {/* Direction Selection */}
            <div>
              <div className="grid grid-cols-3 gap-2 mb-2">
                {DIRECTIONS.map((dir) => (
                  <button
                    key={dir.id}
                    onClick={() => handleDirectionClick(dir)}
                    className={`p-3 rounded-lg border-2 transition-all ${
                      direction === dir.id
                        ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                        : 'bg-white border-gray-300 hover:border-gray-500'
                    }`}
                  >
                    <div className="text-2xl mb-1">{dir.label}</div>
                    <div className="text-xs">{dir.name}</div>
                  </button>
                ))}
              </div>
              <div className="flex gap-2 mt-2">
                {Object.entries(DIRECTION_LABELS).map(([key, label]) => (
                  <button
                    key={key}
                    onClick={() => {
                      if (directionLabel === label) {
                        setDirectionLabel(null)
                        setDirection(null)
                      } else {
                        setDirectionLabel(label)
                        setDirection(key)
                      }
                    }}
                    className={`px-3 py-1.5 rounded-lg border-2 text-sm transition-all ${
                      directionLabel === label
                        ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                        : 'bg-white border-gray-300 hover:border-gray-500'
                    }`}
                  >
                    {label}
                  </button>
                ))}
              </div>
              {!direction && (
                <p className="text-sm text-gray-500 mt-2">{t('preset.no-direction-selected')}</p>
              )}
            </div>

            {/* Focal Length */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.focal-length')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    초점거리(렌즈)는 화각과 배경 흐림 효과를 결정합니다. 짧을수록 넓은 화각, 길수록 좁은 화각과 강한 배경 흐림
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {FOCAL_LENGTHS.map((fl) => {
                  const description = PRESET_DESCRIPTIONS.camera.focalLength[fl.label]
                  return (
                    <div key={fl.value} className="group relative">
                      <button
                        onClick={() => setFocalLength(focalLength === fl.value ? null : fl.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          focalLength === fl.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {fl.label}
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

            {/* Angle */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.angle')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    카메라 앵글은 촬영 각도를 의미합니다. 각도에 따라 피사체의 크기와 분위기가 달라집니다
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {ANGLES.map((a) => {
                  const description = PRESET_DESCRIPTIONS.camera.angle[a.value]
                  return (
                    <div key={a.value} className="group relative">
                      <button
                        onClick={() => setAngle(angle === a.value ? null : a.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          angle === a.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {a.label}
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

            {/* Shot Size */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.shot-size')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    샷 사이즈는 피사체가 화면에 얼마나 크게 보이는지를 결정합니다. 가까울수록 세부 표현 강조
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {SHOT_SIZES.map((ss) => {
                  const description = PRESET_DESCRIPTIONS.camera.shotSize[ss.value]
                  return (
                    <div key={ss.value} className="group relative">
                      <button
                        onClick={() => setShotSize(shotSize === ss.value ? null : ss.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          shotSize === ss.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {ss.label}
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

