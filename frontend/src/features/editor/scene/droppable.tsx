import { dispatch } from "@designcombo/events";
import { ADD_AUDIO, ADD_IMAGE, ADD_VIDEO } from "@designcombo/state";
import { generateId } from "@designcombo/timeline";
import React, { useCallback, useState } from "react";

enum AcceptedDropTypes {
  IMAGE = "image",
  VIDEO = "video",
  AUDIO = "audio"
}

interface DraggedData {
  type: AcceptedDropTypes;
  [key: string]: any;
}

interface DroppableAreaProps {
  children: React.ReactNode;
  className?: string;
  style?: React.CSSProperties;
  onDragStateChange?: (isDragging: boolean) => void;
  id?: string;
}

const useDragAndDrop = (onDragStateChange?: (isDragging: boolean) => void) => {
  const [isPointerInside, setIsPointerInside] = useState(false);
  const [isDraggingOver, setIsDraggingOver] = useState(false);

  const handleDrop = useCallback((draggedData: DraggedData) => {
    const payload = { ...draggedData, id: generateId() };
    
    // 비디오 타입인 경우 URL 검증 (HLS URL 방어 로직)
    if (draggedData.type === AcceptedDropTypes.VIDEO) {
      const videoUrl = draggedData.details?.src || draggedData.src;
      
      // HLS URL이면 경고 및 에러 처리
      if (videoUrl && typeof videoUrl === 'string' && videoUrl.includes('.m3u8')) {
        console.error('HLS URL은 편집 화면에서 지원되지 않습니다. MP4 URL이 필요합니다.', videoUrl);
        // 사용자에게 에러 메시지 표시 (toast 등)
        // 여기서는 콘솔 에러만 출력하고, 필요시 toast 라이브러리를 import하여 사용
        return; // HLS URL이면 드롭 취소
      }
      
      // MP4 URL이 없으면 경고
      if (!videoUrl || (typeof videoUrl === 'string' && videoUrl.trim() === '')) {
        console.warn('비디오 URL이 없습니다.', draggedData);
        return; // URL이 없으면 드롭 취소
      }
    }
    
    switch (draggedData.type) {
      case AcceptedDropTypes.IMAGE:
        dispatch(ADD_IMAGE, { payload });
        break;
      case AcceptedDropTypes.VIDEO:
        dispatch(ADD_VIDEO, { payload });
        break;
      case AcceptedDropTypes.AUDIO:
        dispatch(ADD_AUDIO, { payload });
        break;
    }
  }, []);

  const onDragEnter = useCallback(
    (e: React.DragEvent<HTMLDivElement>) => {
      e.preventDefault();
      
      // 파일 시스템에서 드래그한 경우 (Files 타입)는 처리하지 않음
      // 이 컴포넌트는 에디터 내부 요소 드래그만 처리
      const types = e.dataTransfer?.types || [];
      if (types.includes("Files")) {
        // 파일 시스템 드래그는 Droppable 컴포넌트가 처리하도록 함
        return;
      }
      
      try {
        const draggedDataString = e.dataTransfer?.types[0] as string;
        if (!draggedDataString) return;
        
        // JSON이 아닌 경우 무시 (파일 시스템 드래그 등)
        if (!draggedDataString.startsWith("{") && !draggedDataString.startsWith("[")) {
          return;
        }
        
        const draggedData: DraggedData = JSON.parse(draggedDataString);

        if (!Object.values(AcceptedDropTypes).includes(draggedData.type))
          return;
        setIsDraggingOver(true);
        setIsPointerInside(true);
        onDragStateChange?.(true);
      } catch (error) {
        // JSON 파싱 실패는 무시 (파일 시스템 드래그일 수 있음)
        // console.error("Error parsing dragged data:", error);
      }
    },
    [onDragStateChange]
  );

  const onDragOver = useCallback(
    (e: React.DragEvent<HTMLDivElement>) => {
      e.preventDefault();
      if (isPointerInside) {
        setIsDraggingOver(true);
        onDragStateChange?.(true);
      }
    },
    [isPointerInside, onDragStateChange]
  );

  const onDrop = useCallback(
    (e: React.DragEvent<HTMLDivElement>) => {
      if (!isDraggingOver) return;
      e.preventDefault();
      setIsDraggingOver(false);
      onDragStateChange?.(false);

      // 파일 시스템에서 드래그한 경우는 처리하지 않음
      const types = e.dataTransfer?.types || [];
      if (types.includes("Files")) {
        // 파일 시스템 드롭은 Droppable 컴포넌트가 처리하도록 함
        return;
      }

      try {
        const draggedDataString = e.dataTransfer?.types[0] as string;
        if (!draggedDataString) return;
        
        // JSON이 아닌 경우 무시
        const data = e.dataTransfer!.getData(draggedDataString);
        if (!data || (!data.startsWith("{") && !data.startsWith("["))) {
          return;
        }
        
        const draggedData = JSON.parse(data);
        handleDrop(draggedData);
      } catch (error) {
        // JSON 파싱 실패는 무시 (파일 시스템 드롭일 수 있음)
        // console.error("Error parsing dropped data:", error);
      }
    },
    [isDraggingOver, onDragStateChange, handleDrop]
  );

  const onDragLeave = useCallback(
    (e: React.DragEvent<HTMLDivElement>) => {
      e.preventDefault();
      if (!e.currentTarget.contains(e.relatedTarget as Node)) {
        setIsDraggingOver(false);
        setIsPointerInside(false);
        onDragStateChange?.(false);
      }
    },
    [onDragStateChange]
  );

  return { onDragEnter, onDragOver, onDrop, onDragLeave, isDraggingOver };
};

export const DroppableArea: React.FC<DroppableAreaProps> = ({
  children,
  className,
  style,
  onDragStateChange,
  id
}) => {
  const { onDragEnter, onDragOver, onDrop, onDragLeave } =
    useDragAndDrop(onDragStateChange);

  return (
    <div
      id={id}
      onDragEnter={onDragEnter}
      onDrop={onDrop}
      onDragOver={onDragOver}
      onDragLeave={onDragLeave}
      className={className}
      style={style}
      role="region"
      aria-label="Droppable area for images, videos, and audio"
    >
      {children}
    </div>
  );
};
