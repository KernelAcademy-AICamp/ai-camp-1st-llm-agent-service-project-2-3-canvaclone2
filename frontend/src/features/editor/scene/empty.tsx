import useStore from "../store/use-store";
import { useEffect, useRef, useState } from "react";
import { Droppable } from "@/components/ui/droppable";
import { PlusIcon } from "lucide-react";
import { DroppableArea } from "./droppable";
import { dispatch } from "@designcombo/events";
import { ADD_IMAGE, ADD_VIDEO } from "@designcombo/state";
import { generateId } from "@designcombo/timeline";
import api from "@/lib/api";
import { toast } from "sonner";

const SceneEmpty = () => {
  const [isLoading, setIsLoading] = useState(true);
  const [isUploading, setIsUploading] = useState(false);
  const containerRef = useRef<HTMLDivElement>(null);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [isDraggingOver, setIsDraggingOver] = useState(false);
  const [desiredSize, setDesiredSize] = useState({ width: 0, height: 0 });
  const { size } = useStore();

  useEffect(() => {
    const container = containerRef.current!;
    const PADDING = 96;
    const containerHeight = container.clientHeight - PADDING;
    const containerWidth = container.clientWidth - PADDING;
    const { width, height } = size;

    const desiredZoom = Math.min(
      containerWidth / width,
      containerHeight / height
    );
    setDesiredSize({
      width: width * desiredZoom,
      height: height * desiredZoom
    });
    setIsLoading(false);
  }, [size]);

  const handleFileUpload = async (file: File) => {
    // 파일 타입 확인
    const isImage = file.type.startsWith("image/");
    const isVideo = file.type.startsWith("video/");
    
    if (!isImage && !isVideo) {
      toast.error("이미지 또는 비디오 파일만 업로드할 수 있습니다.");
      return;
    }

    const resourceType = isVideo ? "video" : "image";
    const uploadToastId = `upload-${resourceType}-${Date.now()}`;

    try {
      setIsUploading(true);
      toast.loading(`${resourceType === "video" ? "비디오" : "이미지"}를 업로드하는 중...`, { 
        id: uploadToastId 
      });

      // FormData 생성
      const formData = new FormData();
      formData.append("file", file);
      formData.append("resourceType", resourceType);
      formData.append("category", "other");

      // 서버에 업로드
      const res = await api.post("/files/upload", formData, {
        headers: {
          "Content-Type": "multipart/form-data",
        },
      });

      const fileUrl = res.data.fileUrl || res.data.url;
      const assetId = res.data.assetId;

      if (!fileUrl) {
        throw new Error("업로드된 파일 URL을 받을 수 없습니다.");
      }

      // 절대 URL로 변환 (상대 경로인 경우)
      const absoluteUrl = fileUrl.startsWith("http") 
        ? fileUrl 
        : `${import.meta.env.VITE_API_URL || "http://localhost:8080/api"}${fileUrl}`;

      toast.success(`${resourceType === "video" ? "비디오" : "이미지"}가 업로드되었습니다.`, { 
        id: uploadToastId 
      });

      // 에디터에 추가
      if (isVideo) {
        dispatch(ADD_VIDEO, {
          payload: {
            id: generateId(),
            details: {
              src: absoluteUrl
            },
            metadata: {
              previewUrl: absoluteUrl,
              assetId: assetId
            }
          },
          options: {
            resourceId: "main",
            scaleMode: "fit"
          }
        });
      } else {
        dispatch(ADD_IMAGE, {
          payload: {
            id: generateId(),
            type: "image",
            display: {
              from: 0,
              to: 5000
            },
            details: {
              src: absoluteUrl
            },
            metadata: {
              assetId: assetId
            }
          },
          options: {}
        });
      }

      console.log(`File uploaded successfully: ${absoluteUrl}, AssetId: ${assetId}`);
    } catch (error: any) {
      console.error("File upload error:", error);
      const errorMessage = error.response?.data?.message || 
                          error.message || 
                          `${resourceType === "video" ? "비디오" : "이미지"} 업로드에 실패했습니다.`;
      toast.error(errorMessage, { id: uploadToastId });
    } finally {
      setIsUploading(false);
    }
  };

  const onSelectFiles = async (files: File[]) => {
    if (files.length === 0) {
      return;
    }

    // 첫 번째 파일만 처리 (여러 파일 업로드는 나중에 확장 가능)
    const file = files[0];
    await handleFileUpload(file);
  };

  const handleFileInputChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const files = e.target.files;
    if (files && files.length > 0) {
      await handleFileUpload(files[0]);
      // 같은 파일을 다시 선택할 수 있도록 input 값 초기화
      if (fileInputRef.current) {
        fileInputRef.current.value = "";
      }
    }
  };

  const handleClick = () => {
    fileInputRef.current?.click();
  };

  return (
    <div ref={containerRef} className="absolute z-50 flex h-full w-full flex-1">
      {!isLoading ? (
        <>
          <input
            ref={fileInputRef}
            type="file"
            accept="image/*,video/*"
            onChange={handleFileInputChange}
            className="hidden"
            id="scene-upload-input"
            disabled={isUploading}
          />
          <Droppable
            maxFileCount={1}
            maxSize={100 * 1024 * 1024} // 100MB
            disabled={isUploading}
            onValueChange={onSelectFiles}
            accept={{
              "image/*": [],
              "video/*": []
            }}
            className="h-full w-full flex-1 bg-background"
          >
            <DroppableArea
              onDragStateChange={setIsDraggingOver}
              className={`absolute left-1/2 top-1/2 flex -translate-x-1/2 -translate-y-1/2 transform items-center justify-center border border-dashed text-center transition-colors duration-200 ease-in-out ${
                isDraggingOver ? "border-white bg-white/10" : "border-white/15"
              } ${isUploading ? "opacity-50 pointer-events-none" : ""}`}
              style={{
                width: desiredSize.width,
                height: desiredSize.height
              }}
            >
              <label
                htmlFor="scene-upload-input"
                className={`flex flex-col items-center justify-center gap-4 pb-12 cursor-pointer ${
                  isUploading ? "pointer-events-none" : ""
                }`}
                onClick={(e) => {
                  // label의 기본 동작은 input을 클릭하는 것이므로
                  // 여기서는 추가 작업이 필요 없지만, 확실하게 하기 위해
                  e.stopPropagation();
                }}
              >
                <div className="hover:bg-primary-dark cursor-pointer rounded-md border bg-primary p-2 text-secondary transition-colors duration-200">
                  <PlusIcon className="h-5 w-5" aria-hidden="true" />
                </div>
                <div className="flex flex-col gap-px">
                  <p className="text-sm text-muted-foreground">Click to upload</p>
                  <p className="text-xs text-muted-foreground/70">
                    Or drag and drop files here
                  </p>
                </div>
              </label>
            </DroppableArea>
          </Droppable>
        </>
      ) : (
        <div className="flex flex-1 items-center justify-center bg-background-subtle text-sm text-muted-foreground">
          Loading...
        </div>
      )}
    </div>
  );
};

export default SceneEmpty;
