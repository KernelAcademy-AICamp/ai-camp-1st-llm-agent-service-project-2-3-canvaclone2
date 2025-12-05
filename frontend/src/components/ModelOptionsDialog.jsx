import { X } from 'lucide-react'
import { useState, useEffect } from 'react'
import { useQuery } from '@tanstack/react-query'
import { useLanguageStore } from '../store/languageStore'
import { translations } from '../locales/translations'
import api from '../lib/api'

const ASPECT_RATIOS = [
  { value: '16:9', label: '16:9' },
  { value: '9:16', label: '9:16' },
  { value: '1:1', label: '1:1' },
  { value: '4:3', label: '4:3' },
  { value: '3:4', label: '3:4' },
  { value: '3:2', label: '3:2' },
  { value: '2:3', label: '2:3' },
  { value: '5:4', label: '5:4' },
  { value: '4:5', label: '4:5' },
  { value: '21:9', label: '21:9' },
  { value: 'auto', label: 'Auto' },
]

// 이미지 탭용 모델 목록
// supportsReference: 참조 이미지 지원 여부
const IMAGE_MODELS = [
  // 이미지 일관성 유지 지원 모델 (참조 이미지 지원)
  { id: 'nano-banana', name: 'Nano-Banana', credit: 1, supportsReference: true, category: 'consistency' },
  { id: 'nano-banana-pro', name: 'Nano-Banana Pro', credit: 3, supportsReference: true, category: 'consistency' },
  { id: 'google-imagen-3', name: 'Google Imagen 3', credit: 1, supportsReference: true, category: 'consistency' },
  { id: 'seedean-v3', name: 'Seedean V3', credit: 2, supportsReference: true, category: 'consistency' },
  { id: 'stable-diffusion', name: 'Stable Diffusion', credit: 1, supportsReference: true, category: 'consistency' },
  // 프롬프트만으로 생성되는 모델
  { id: 'midjourney', name: 'Midjourney', credit: 3, supportsReference: false, category: 'prompt-only' },
]

// 비디오 탭용 모델 목록
// supportsStartEnd: 시작/끝 이미지 모두 지원 여부 (false면 시작 이미지만 지원)
// supportsVideoInput: 비디오 입력 지원 여부 (video-to-video)
const VIDEO_MODELS = [
  // video-to-video를 지원하는 모델
  { id: 'sora-2', name: 'OpenAI Sora 2', supportsStartEnd: false, supportsVideoInput: true, credit: 8 },
  // 시작과 끝 이미지를 모두 지원하는 모델
  { id: 'veo3.1-fast', name: 'Google Veo 3.1 Fast', supportsStartEnd: true, supportsVideoInput: false, credit: 6 },
  // 시작 이미지만 지원하는 모델
  { id: 'veo3.1', name: 'Google Veo 3.1', supportsStartEnd: false, supportsVideoInput: false, credit: 7 },
  { id: 'hailuo-2.3', name: 'Hailuo 2.3', supportsStartEnd: false, supportsVideoInput: false, credit: 6 },
  { id: 'hailuo-2.3-fast', name: 'Hailuo 2.3 Fast', supportsStartEnd: false, supportsVideoInput: false, credit: 6 },
  { id: 'seedance-v1', name: 'Seedance V1', supportsStartEnd: false, supportsVideoInput: false, credit: 5 },
]

// 립싱크 탭용 모델 목록
const LIPSYNC_MODELS = [
  { id: 'lipsync-1', name: 'LipSync Model 1' },
]

// 수정 탭용 모델 목록
const TRANSFORM_MODELS = [
  { id: 'transform-1', name: 'Transform Model 1' },
]

export default function ModelOptionsDialog({ 
  isOpen, 
  onClose, 
  aspectRatio, 
  onAspectRatioChange,
  activeTab = 'image',
  selectedModel,
  onModelChange,
  onOptionsChange
}) {
  const { language } = useLanguageStore()
  const t = (key) => translations[language]?.[key] || key
  
  // Hailuo 모델 옵션 상태
  const [hailuoOptions, setHailuoOptions] = useState({
    quality: null,
    resolution: null,
    duration: null
  })
  
  // 모델 변경 시 옵션 초기화
  useEffect(() => {
    if (isHailuoModel) {
      // Hailuo 모델로 변경될 때만 초기화 (다른 모델에서 돌아올 때)
      setHailuoOptions({
        quality: null,
        resolution: null,
        duration: null
      })
    }
  }, [selectedModel])
  
  // 모델 스키마 조회 (Hailuo 모델일 때만)
  const isHailuoModel = selectedModel === 'hailuo-2.3' || selectedModel === 'hailuo-2.3-fast'
  const { data: modelSchema, isLoading: isLoadingSchema, error: schemaError } = useQuery({
    queryKey: ['model-schema', selectedModel],
    queryFn: async () => {
      try {
        const res = await api.get(`/models/${selectedModel}/schema`)
        return res.data
      } catch (error) {
        console.error('모델 스키마 조회 실패:', error)
        // 에러가 발생해도 null을 반환하여 기본 옵션을 사용할 수 있도록 함
        return null
      }
    },
    enabled: isOpen && isHailuoModel,
    staleTime: 5 * 60 * 1000, // 5분간 캐시
    retry: 1, // 1번만 재시도
  })
  
  // 스키마에서 옵션 추출
  const extractOptions = (schema) => {
    if (!schema || !schema.properties) return null
    
    const options = {}
    const properties = schema.properties
    
    // quality 옵션 추출
    if (properties.quality) {
      options.quality = {
        enum: properties.quality.enum || properties.quality.anyOf?.map(item => item.const || item.enum?.[0]).filter(Boolean) || [],
        default: properties.quality.default,
        title: properties.quality.title || 'Quality'
      }
    } else if (properties.quality_level) {
      options.quality = {
        enum: properties.quality_level.enum || properties.quality_level.anyOf?.map(item => item.const || item.enum?.[0]).filter(Boolean) || [],
        default: properties.quality_level.default,
        title: properties.quality_level.title || 'Quality'
      }
    }
    
    // resolution 옵션 추출
    if (properties.resolution) {
      options.resolution = {
        enum: properties.resolution.enum || properties.resolution.anyOf?.map(item => item.const || item.enum?.[0]).filter(Boolean) || [],
        default: properties.resolution.default,
        title: properties.resolution.title || 'Resolution'
      }
    }
    
    // duration 옵션 추출
    if (properties.duration) {
      options.duration = {
        enum: properties.duration.enum || properties.duration.anyOf?.map(item => item.const || item.enum?.[0]).filter(Boolean) || [],
        default: properties.duration.default,
        title: properties.duration.title || 'Duration',
        type: properties.duration.type
      }
    }
    
    return options
  }
  
  const schemaOptions = modelSchema ? extractOptions(modelSchema) : null
  
  // 옵션 변경 시 부모 컴포넌트에 전달
  useEffect(() => {
    if (onOptionsChange && isHailuoModel) {
      onOptionsChange(hailuoOptions)
    }
  }, [hailuoOptions, isHailuoModel, onOptionsChange])
  
  // 스키마 로드 시 기본값 설정
  useEffect(() => {
    if (isHailuoModel) {
      if (schemaOptions) {
        // duration 기본값: hailuo 모델은 6초, 10초만 지원 (20초는 지원하지 않음)
        const defaultDuration = schemaOptions.duration?.default || schemaOptions.duration?.enum?.[0] || 6
        const newOptions = {
          quality: schemaOptions.quality?.default || schemaOptions.quality?.enum?.[0] || null, // Quality는 API 스키마 확인 필요
          resolution: schemaOptions.resolution?.default || schemaOptions.resolution?.enum?.[0] || '768P', // 기본값 768P
          duration: defaultDuration
        }
        // 기존 값이 없을 때만 설정
        if (!hailuoOptions.quality && !hailuoOptions.resolution && !hailuoOptions.duration) {
          setHailuoOptions(newOptions)
        }
      } else if (!isLoadingSchema) {
        // 스키마를 가져오지 못한 경우 기본값 설정
        if (!hailuoOptions.quality && !hailuoOptions.resolution && !hailuoOptions.duration) {
          setHailuoOptions({
            quality: null, // Quality는 API 스키마 확인 필요
            resolution: '768P', // Replicate 문서: 768p, 1080p 지원
            duration: 6
          })
        }
      }
    }
  }, [schemaOptions, isLoadingSchema, selectedModel, isHailuoModel])
  
  // 탭별 모델 목록 가져오기
  const getModelsForTab = () => {
    switch (activeTab) {
      case 'image':
        return IMAGE_MODELS
      case 'video':
        return VIDEO_MODELS
      case 'lipsync':
        return LIPSYNC_MODELS
      case 'transform':
        return TRANSFORM_MODELS
      default:
        return IMAGE_MODELS
    }
  }

  const models = getModelsForTab()
  
  if (!isOpen) return null

  // 탭별 제목
  const getTitle = () => {
    switch (activeTab) {
      case 'image':
        return '이미지 생성 옵션'
      case 'video':
        return '영상 생성 옵션'
      case 'lipsync':
        return '립싱크 옵션'
      case 'transform':
        return '수정 옵션'
      default:
        return t('component.model-options')
    }
  }

  return (
    <div className="fixed inset-0 bg-black/50 backdrop-blur-sm flex items-center justify-center z-50 p-4">
      <div className="bg-white rounded-2xl max-w-2xl w-full max-h-[90vh] overflow-y-auto shadow-2xl">
        <div className="p-6">
          <div className="flex items-center justify-between mb-6">
            <h3 className="text-xl font-bold">{getTitle()}</h3>
            <button
              onClick={onClose}
              className="p-2 hover:bg-gray-100 rounded-full transition-colors"
            >
              <X className="w-5 h-5" />
            </button>
          </div>

          <div className="space-y-6">
            {/* 모델 선택 (모든 탭) */}
            <div>
              <label className="block text-sm font-semibold mb-3">모델 선택</label>
              
              {/* 이미지 탭: 일관성 지원 / 프롬프트만 구분 */}
              {activeTab === 'image' && (
                <div className="space-y-4">
                  {/* 이미지 일관성 유지 지원 모델 */}
                  <div>
                    <label className="block text-xs font-medium text-gray-600 mb-2">
                      📷 이미지 일관성 유지 지원 (참조 이미지 사용 가능)
                    </label>
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                      {models.filter(m => m.supportsReference).map((model) => (
                        <button
                          key={model.id}
                          onClick={() => onModelChange && onModelChange(model.id)}
                          className={`px-4 py-2 rounded-lg border-2 text-sm transition-all flex flex-col items-center gap-1 relative ${
                            selectedModel === model.id
                              ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                              : 'bg-white border-gray-300 hover:border-gray-500'
                          }`}
                        >
                          <span>{model.name}</span>
                          {model.credit && <span className="text-xs opacity-70">{model.credit} 크레딧</span>}
                          <span className="absolute top-1 right-1 text-[10px] bg-purple-100 text-purple-700 px-1.5 py-0.5 rounded">참조</span>
                        </button>
                      ))}
                    </div>
                  </div>
                  
                  {/* 프롬프트만으로 생성되는 모델 */}
                  <div>
                    <label className="block text-xs font-medium text-gray-600 mb-2">
                      ✨ 프롬프트만으로 생성
                    </label>
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                      {models.filter(m => !m.supportsReference).map((model) => (
                        <button
                          key={model.id}
                          onClick={() => onModelChange && onModelChange(model.id)}
                          className={`px-4 py-2 rounded-lg border-2 text-sm transition-all flex flex-col items-center gap-1 ${
                            selectedModel === model.id
                              ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                              : 'bg-white border-gray-300 hover:border-gray-500'
                          }`}
                        >
                          <span>{model.name}</span>
                          {model.credit && <span className="text-xs opacity-70">{model.credit} 크레딧</span>}
                        </button>
                      ))}
                    </div>
                  </div>
                </div>
              )}
              
              {/* 비디오 탭: 시작/끝 이미지 지원 구분 */}
              {activeTab === 'video' && (
                <div className="space-y-4">
                  {/* video-to-video를 지원하는 모델 */}
                  <div>
                    <label className="block text-xs font-medium text-gray-600 mb-2">
                      🎞️ 비디오 입력 지원 (Video-to-Video)
                    </label>
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                      {models.filter(m => m.supportsVideoInput).map((model) => (
                        <button
                          key={model.id}
                          onClick={() => onModelChange && onModelChange(model.id)}
                          className={`px-4 py-2 rounded-lg border-2 text-sm transition-all flex flex-col items-center gap-1 relative ${
                            selectedModel === model.id
                              ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                              : 'bg-white border-gray-300 hover:border-gray-500'
                          }`}
                        >
                          <span>{model.name}</span>
                          {model.credit && <span className="text-xs opacity-70">{model.credit} 크레딧</span>}
                          <span className="absolute top-1 right-1 text-[10px] bg-blue-100 text-blue-700 px-1.5 py-0.5 rounded">비디오</span>
                        </button>
                      ))}
                    </div>
                  </div>
                  
                  {/* 시작과 끝 이미지를 모두 지원하는 모델 */}
                  <div>
                    <label className="block text-xs font-medium text-gray-600 mb-2">
                      🎬 시작 이미지 + 끝 이미지 지원
                    </label>
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                      {models.filter(m => m.supportsStartEnd && !m.supportsVideoInput).map((model) => (
                        <button
                          key={model.id}
                          onClick={() => onModelChange && onModelChange(model.id)}
                          className={`px-4 py-2 rounded-lg border-2 text-sm transition-all flex flex-col items-center gap-1 relative ${
                            selectedModel === model.id
                              ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                              : 'bg-white border-gray-300 hover:border-gray-500'
                          }`}
                        >
                          <span>{model.name}</span>
                          {model.credit && <span className="text-xs opacity-70">{model.credit} 크레딧</span>}
                          <span className="absolute top-1 right-1 text-[10px] bg-green-100 text-green-700 px-1.5 py-0.5 rounded">시작+끝</span>
                        </button>
                      ))}
                    </div>
                  </div>
                  
                  {/* 시작 이미지만 지원하는 모델 */}
                  <div>
                    <label className="block text-xs font-medium text-gray-600 mb-2">
                      🎥 시작 이미지만 지원
                    </label>
                    <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                      {models.filter(m => !m.supportsStartEnd && !m.supportsVideoInput).map((model) => (
                        <button
                          key={model.id}
                          onClick={() => onModelChange && onModelChange(model.id)}
                          className={`px-4 py-2 rounded-lg border-2 text-sm transition-all flex flex-col items-center gap-1 ${
                            selectedModel === model.id
                              ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                              : 'bg-white border-gray-300 hover:border-gray-500'
                          }`}
                        >
                          <span>{model.name}</span>
                          {model.credit && <span className="text-xs opacity-70">{model.credit} 크레딧</span>}
                        </button>
                      ))}
                    </div>
                  </div>
                </div>
              )}
              
              {/* 다른 탭 (lipsync, transform) */}
              {(activeTab === 'lipsync' || activeTab === 'transform') && (
                <div className="grid grid-cols-2 sm:grid-cols-3 gap-2">
                  {models.map((model) => (
                    <button
                      key={model.id}
                      onClick={() => onModelChange && onModelChange(model.id)}
                      className={`px-4 py-2 rounded-lg border-2 text-sm transition-all flex flex-col items-center gap-1 ${
                        selectedModel === model.id
                          ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                          : 'bg-white border-gray-300 hover:border-gray-500'
                      }`}
                    >
                      <span>{model.name}</span>
                      {model.credit && <span className="text-xs opacity-70">{model.credit} 크레딧</span>}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* 이미지 탭: 비율 선택 */}
            {activeTab === 'image' && (
              <div>
                <label className="block text-sm font-semibold mb-3">비율 선택</label>
                <div className="grid grid-cols-4 gap-2">
                  {ASPECT_RATIOS.map((ratio) => (
                    <button
                      key={ratio.value}
                      onClick={() => {
                        onAspectRatioChange(ratio.value)
                      }}
                      className={`px-3 py-2 rounded-lg border-2 text-sm transition-all ${
                        aspectRatio === ratio.value
                          ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                          : 'bg-white border-gray-300 hover:border-gray-500'
                      }`}
                    >
                      {ratio.label}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {/* 비디오 탭: 모델별 옵션 */}
            {activeTab === 'video' && selectedModel === 'veo3.1' && (
              <div className="space-y-4">
                <div>
                  <label className="block text-sm font-semibold mb-3">First/Last</label>
                  <div className="flex gap-2">
                    <button className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm">
                      Fun
                    </button>
                    <button className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm">
                      Quality
                    </button>
                  </div>
                </div>
                <div>
                  <label className="block text-sm font-semibold mb-3">속도</label>
                  <div className="flex gap-2">
                    <button className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm">
                      느림
                    </button>
                    <button className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm">
                      보통
                    </button>
                    <button className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm">
                      빠름
                    </button>
                  </div>
                </div>
                <div>
                  <label className="block text-sm font-semibold mb-3">비율</label>
                  <div className="grid grid-cols-3 gap-2">
                    {['16:9', '9:16', '1:1'].map((ratio) => (
                      <button
                        key={ratio}
                        onClick={() => onAspectRatioChange(ratio)}
                        className={`px-3 py-2 rounded-lg border-2 text-sm transition-all ${
                          aspectRatio === ratio
                            ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                            : 'bg-white border-gray-300 hover:border-gray-500'
                        }`}
                      >
                        {ratio}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            )}

            {activeTab === 'video' && (selectedModel === 'hailuo-2.3' || selectedModel === 'hailuo-2.3-fast') && (
              <div className="space-y-4">
                {isLoadingSchema ? (
                  <div className="text-center py-4 text-gray-500">옵션 로딩 중...</div>
                ) : (
                  <>
                    {/* 비율 선택 옵션 */}
                    <div>
                      <label className="block text-sm font-semibold mb-3">비율 선택</label>
                      <div className="grid grid-cols-4 gap-2">
                        {ASPECT_RATIOS.filter(ratio => ratio.value !== 'auto').map((ratio) => (
                          <button
                            key={ratio.value}
                            onClick={() => {
                              onAspectRatioChange(ratio.value)
                            }}
                            className={`px-3 py-2 rounded-lg border-2 text-sm transition-all ${
                              aspectRatio === ratio.value
                                ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                                : 'bg-white border-gray-300 hover:border-gray-500'
                            }`}
                          >
                            {ratio.label}
                          </button>
                        ))}
                      </div>
                    </div>
                    
                    {/* 퀄리티 옵션 - API 스키마에 있는 경우에만 표시 */}
                    {schemaOptions?.quality?.enum && schemaOptions.quality.enum.length > 0 && (
                      <div>
                        <label className="block text-sm font-semibold mb-3">퀄리티</label>
                        <div className="flex gap-2 flex-wrap">
                          {schemaOptions.quality.enum.map((value) => (
                            <button
                              key={value}
                              onClick={() => setHailuoOptions(prev => ({ ...prev, quality: value }))}
                              className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                                hailuoOptions.quality === value
                                  ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                                  : 'bg-white border-gray-300 hover:border-gray-500'
                              }`}
                            >
                              {value}
                            </button>
                          ))}
                        </div>
                      </div>
                    )}
                    
                    {/* 해상도 옵션 */}
                    <div>
                      <label className="block text-sm font-semibold mb-3">해상도</label>
                      <div className="flex gap-2 flex-wrap">
                        {schemaOptions?.resolution?.enum && schemaOptions.resolution.enum.length > 0 ? (
                          schemaOptions.resolution.enum.map((value) => (
                            <button
                              key={value}
                              onClick={() => setHailuoOptions(prev => ({ ...prev, resolution: value }))}
                              className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                                hailuoOptions.resolution === value
                                  ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                                  : 'bg-white border-gray-300 hover:border-gray-500'
                              }`}
                            >
                              {value}
                            </button>
                          ))
                        ) : (
                          // 기본 옵션 (스키마에서 가져오지 못한 경우)
                          // Replicate 문서: 768p, 1080p 지원 (1080p는 6초로 제한)
                          ['768P', '1080P'].map((value) => (
                            <button
                              key={value}
                              onClick={() => setHailuoOptions(prev => ({ ...prev, resolution: value }))}
                              className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                                hailuoOptions.resolution === value
                                  ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                                  : 'bg-white border-gray-300 hover:border-gray-500'
                              }`}
                            >
                              {value}
                            </button>
                          ))
                        )}
                      </div>
                    </div>
                    
                    {/* 영상 길이 옵션 */}
                    <div>
                      <label className="block text-sm font-semibold mb-3">영상 길이</label>
                      <div className="flex gap-2 flex-wrap">
                        {schemaOptions?.duration?.enum && schemaOptions.duration.enum.length > 0 ? (
                          schemaOptions.duration.enum.map((value) => (
                            <button
                              key={value}
                              onClick={() => setHailuoOptions(prev => ({ ...prev, duration: value }))}
                              className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                                hailuoOptions.duration === value
                                  ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                                  : 'bg-white border-gray-300 hover:border-gray-500'
                              }`}
                            >
                              {value}초
                            </button>
                          ))
                        ) : (
                          // 기본 옵션 (스키마에서 가져오지 못한 경우)
                          // Replicate 문서: hailuo-2.3은 6초, 10초만 지원 (20초는 지원하지 않음)
                          [6, 10].map((value) => (
                            <button
                              key={value}
                              onClick={() => setHailuoOptions(prev => ({ ...prev, duration: value }))}
                              className={`px-4 py-2 rounded-lg border-2 text-sm transition-all ${
                                hailuoOptions.duration === value
                                  ? 'bg-[#FFD900] border-gray-800 text-black font-bold'
                                  : 'bg-white border-gray-300 hover:border-gray-500'
                              }`}
                            >
                              {value}초
                            </button>
                          ))
                        )}
                      </div>
                    </div>
                  </>
                )}
              </div>
            )}

            {activeTab === 'video' && selectedModel === 'seedance-v1' && (
              <div className="space-y-4">
                <div>
                  <label className="block text-sm font-semibold mb-3">모델 비전</label>
                  <div className="flex gap-2">
                    {['1.0', '1.5', '2.0'].map((vision) => (
                      <button
                        key={vision}
                        className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm"
                      >
                        {vision}
                      </button>
                    ))}
                  </div>
                </div>
                <div>
                  <label className="block text-sm font-semibold mb-3">해상도</label>
                  <div className="grid grid-cols-3 gap-2">
                    {['512x512', '768x768', '1024x1024'].map((res) => (
                      <button
                        key={res}
                        className="px-3 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm"
                      >
                        {res}
                      </button>
                    ))}
                  </div>
                </div>
                <div>
                  <label className="block text-sm font-semibold mb-3">영상 길이</label>
                  <div className="flex gap-2">
                    {['5s', '10s', '20s'].map((length) => (
                      <button
                        key={length}
                        className="px-4 py-2 rounded-lg border-2 border-gray-300 bg-white hover:border-gray-500 text-sm"
                      >
                        {length}
                      </button>
                    ))}
                  </div>
                </div>
              </div>
            )}
          </div>

          <div className="mt-6 pt-6 border-t flex justify-end gap-3">
            <button
              onClick={onClose}
              className="px-4 py-2 rounded-lg border border-gray-300 hover:bg-gray-50 transition-colors"
            >
              {t('common.cancel')}
            </button>
            <button
              onClick={onClose}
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

