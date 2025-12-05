import Draggable from "@/components/shared/draggable";
import { ScrollArea } from "@/components/ui/scroll-area";
import { HorizontalScroll } from "@/components/ui/horizontal-scroll";
import { dispatch } from "@designcombo/events";
import { ADD_AUDIO, ADD_ITEMS } from "@designcombo/state";
import { IAudio } from "@designcombo/types";
import { Music } from "lucide-react";
import { useIsDraggingOverTimeline } from "../hooks/is-dragging-over-timeline";
import React from "react";
import { generateId } from "@designcombo/timeline";
import { AUDIOS } from "../data/audio";
import { EDIT_OBJECT } from "@designcombo/state";
import { fetchAudioDuration } from "../utils/audio-duration";

export const Audios = () => {
  const isDraggingOverTimeline = useIsDraggingOverTimeline();
  // const [loadingAudioId, setLoadingAudioId] = React.useState<string | null>(null); // Removed

  const handleAddAudio = async (payload: Partial<IAudio>) => {
    const audioId = generateId();
    payload.id = audioId;

    // 최대 오디오 길이 제한 (5분 = 300초) - 너무 긴 파일은 Remotion이 처리 못함
    const MAX_AUDIO_DURATION = 300000; // 5분
    const DEFAULT_DURATION = 30000; // 기본값 30초

    // 1. 실제 오디오 길이 가져오기
    let realDuration = DEFAULT_DURATION;
    if (payload.details?.src) {
      try {
        const fetchedDuration = await fetchAudioDuration(payload.details.src);
        if (fetchedDuration > 0) {
          realDuration = fetchedDuration;
        }
        console.log(`🎵 Fetched audio duration: ${realDuration}ms (${realDuration/1000}초)`);
      } catch (e) {
        console.warn("Failed to get duration, using default", e);
      }
    }

    // 2. 타임라인에 표시할 길이 (최대 5분으로 제한)
    const displayDuration = Math.min(realDuration, MAX_AUDIO_DURATION);

    payload.details = {
      ...(payload.details ?? {}),
      volume: payload.details?.volume ?? 100,
      originalDuration: realDuration, // 실제 길이 저장
    } as any;

    payload.display = {
      from: 0,
      to: displayDuration // 제한된 길이
    };

    payload.trim = {
      from: 0,
      to: displayDuration
    };

    payload.duration = displayDuration;

    console.log("🎵 Adding audio:", {
      id: payload.id,
      originalDuration: `${realDuration}ms (${realDuration/1000}초)`,
      displayDuration: `${displayDuration}ms (${displayDuration/1000}초)`
    });

    dispatch(ADD_AUDIO, {
      payload,
      options: {}
    });
  };

  // Main view
  return (
    <div className="flex flex-1 flex-col max-w-full">
      <div className="text-text-primary flex h-12 flex-none items-center px-4 text-sm font-medium">
        Audios
      </div>
      <ScrollArea className="flex-1 h-[calc(100%-98px)] max-w-full">
        <div className="flex flex-col px-2">
          {AUDIOS.map((audio, index) => {
            return (
              <AudioItem
                shouldDisplayPreview={!isDraggingOverTimeline}
                handleAddAudio={handleAddAudio}
                audio={audio}
                key={index}
              />
            );
          })}
        </div>
      </ScrollArea>
    </div>
  );
};

const AudioItem = ({
  handleAddAudio,
  audio,
  shouldDisplayPreview
}: {
  handleAddAudio: (payload: Partial<IAudio>) => void;
  audio: Partial<IAudio>;
  shouldDisplayPreview: boolean;
}) => {
  const [mouseDownPos, setMouseDownPos] = React.useState<{ x: number; y: number } | null>(null);
  const [hasDragged, setHasDragged] = React.useState(false);
  
  const style = React.useMemo(
    () => ({
      backgroundImage:
        "url(https://cdn.designcombo.dev/thumbnails/music-preview.png)",
      backgroundSize: "cover",
      width: "70px",
      height: "70px"
    }),
    []
  );

  const handleMouseDown = (e: React.MouseEvent) => {
    setMouseDownPos({ x: e.clientX, y: e.clientY });
    setHasDragged(false);
  };

  const handleMouseMove = (e: React.MouseEvent) => {
    if (mouseDownPos) {
      const distance = Math.sqrt(
        Math.pow(e.clientX - mouseDownPos.x, 2) + 
        Math.pow(e.clientY - mouseDownPos.y, 2)
      );
      // 5픽셀 이상 이동하면 드래그로 간주
      if (distance > 5) {
        setHasDragged(true);
      }
    }
  };

  const handleClick = (e: React.MouseEvent) => {
    // 드래그가 발생했으면 클릭 무시
    if (hasDragged) {
      e.preventDefault();
      e.stopPropagation();
      setMouseDownPos(null);
      setHasDragged(false);
      return;
    }
    handleAddAudio(audio);
    setMouseDownPos(null);
    setHasDragged(false);
  };

  return (
    <Draggable
      data={audio}
      renderCustomPreview={<div style={style} />}
      shouldDisplayPreview={shouldDisplayPreview}
    >
      <div
        draggable={false}
        onMouseDown={handleMouseDown}
        onMouseMove={handleMouseMove}
        onClick={handleClick}
        style={{
          display: "grid",
          gridTemplateColumns: "48px 1fr"
        }}
        className="flex cursor-pointer gap-4  py-1 text-sm hover:bg-zinc-800/70"
      >
        <div className="flex h-12 items-center justify-center bg-zinc-800">
          <Music width={16} />
        </div>
        <div className="flex flex-col justify-center">
          <div>{audio.name}</div>
          <div className="text-zinc-400">{audio.metadata?.author}</div>
          {audio.metadata?.mood && (
            <div className="text-xs text-zinc-500">{audio.metadata.mood}</div>
          )}
        </div>
      </div>
    </Draggable>
  );
};
