import { X, Info } from 'lucide-react'
import { useState, useEffect } from 'react'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import { PRESET_DESCRIPTIONS } from '../data/presetDescriptions'

const WEATHER_TIME = [
  { value: 'morning-sun', label: '아침 햇살' },
  { value: 'noon-sun', label: '한낮 태양' },
  { value: 'golden-hour', label: '골든 아워' },
  { value: 'rain', label: '비' },
  { value: 'cloudy', label: '흐림' },
  { value: 'snow', label: '눈' },
]

const COLOR_TEMPERATURE = [
  { value: '3200K', label: '3200K' },
  { value: '4000K', label: '4000K' },
  { value: '5600K', label: '5600K' },
  { value: '6500K', label: '6500K' },
]

const LIGHTING_TYPES = [
  { value: 'spotlight', label: '스포트라이트' },
  { value: 'top-light', label: '탑 라이트' },
  { value: 'ambient', label: '환경광' },
  { value: 'tungsten', label: '텅스텐' },
  { value: 'led', label: 'LED' },
  { value: 'color-light', label: '컬러 라이트' },
]

export default function LightingPresetDialog({ isOpen, onClose, onApply, initialPreset = null }) {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key

  const [weatherTime, setWeatherTime] = useState(initialPreset?.weatherTime || null)
  const [colorTemp, setColorTemp] = useState(initialPreset?.colorTemperature || null)
  const [lightingType, setLightingType] = useState(initialPreset?.lightingType || null)

  // initialPreset이 변경되면 상태 업데이트
  useEffect(() => {
    if (initialPreset) {
      setWeatherTime(initialPreset.weatherTime || null)
      setColorTemp(initialPreset.colorTemperature || null)
      setLightingType(initialPreset.lightingType || null)
    }
  }, [initialPreset])

  if (!isOpen) return null

  const handleApply = () => {
    const preset = {
      weatherTime,
      colorTemperature: colorTemp,
      lightingType,
    }
    onApply(preset)
    onClose()
  }

  return (
    <div className="fixed inset-0 bg-black/50 backdrop-blur-sm flex items-center justify-center z-50 p-4">
      <div className="bg-white rounded-2xl max-w-2xl w-full max-h-[90vh] overflow-y-auto shadow-2xl">
        <div className="p-6">
          <div className="flex items-center justify-between mb-6">
            <h3 className="text-xl font-bold">{t('preset.lighting-title')}</h3>
            <button
              onClick={onClose}
              className="p-2 hover:bg-gray-100 rounded-full transition-colors"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          <div className="space-y-6">
            {/* Weather/Time */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.weather-time')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    날씨와 시간대에 따라 조명의 색감과 강도가 달라집니다
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {WEATHER_TIME.map((wt) => {
                  const description = PRESET_DESCRIPTIONS.lighting.weatherTime[wt.value]
                  return (
                    <div key={wt.value} className="group relative">
                      <button
                        onClick={() => setWeatherTime(weatherTime === wt.value ? null : wt.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          weatherTime === wt.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {wt.label}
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

            {/* Color Temperature */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.color-temperature')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    색온도(K)는 조명의 색감을 결정합니다. 낮을수록 따뜻한 톤, 높을수록 차가운 톤
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {COLOR_TEMPERATURE.map((ct) => {
                  const description = PRESET_DESCRIPTIONS.lighting.colorTemperature[ct.value]
                  return (
                    <div key={ct.value} className="group relative">
                      <button
                        onClick={() => setColorTemp(colorTemp === ct.value ? null : ct.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          colorTemp === ct.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {ct.label}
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

            {/* Lighting Type */}
            <div>
              <div className="flex items-center gap-2 mb-3">
                <h4 className="text-sm font-semibold">{t('preset.lighting-type')}</h4>
                <div className="group relative">
                  <Info className="w-4 h-4 text-gray-400 cursor-help" />
                  <div className="absolute left-0 bottom-full mb-2 w-64 p-2 bg-gray-800 text-white text-xs rounded-lg opacity-0 group-hover:opacity-100 transition-opacity pointer-events-none z-10">
                    조명 타입은 빛의 방향과 특성을 결정합니다. 각 타입마다 다른 분위기를 연출합니다
                  </div>
                </div>
              </div>
              <div className="flex flex-wrap gap-2">
                {LIGHTING_TYPES.map((lt) => {
                  const description = PRESET_DESCRIPTIONS.lighting.lightingType[lt.value]
                  return (
                    <div key={lt.value} className="group relative">
                      <button
                        onClick={() => setLightingType(lightingType === lt.value ? null : lt.value)}
                        className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                          lightingType === lt.value
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {lt.label}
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

