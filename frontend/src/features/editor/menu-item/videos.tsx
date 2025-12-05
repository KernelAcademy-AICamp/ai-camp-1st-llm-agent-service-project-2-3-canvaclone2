import Draggable from "@/components/shared/draggable";
import { ScrollArea } from "@/components/ui/scroll-area";
import { dispatch } from "@designcombo/events";
import { ADD_VIDEO } from "@designcombo/state";
import { generateId } from "@designcombo/timeline";
import { IVideo } from "@designcombo/types";
import React, { useState, useEffect } from "react";
import { useIsDraggingOverTimeline } from "../hooks/is-dragging-over-timeline";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { Search, Loader2, PlusIcon } from "lucide-react";
import { useS3Videos } from "@/hooks/use-s3-videos";
import { ImageLoading } from "@/components/ui/image-loading";
import useStore from "../store/use-store";
import { useAuthStore } from "@/store/authStore";

export const Videos = () => {
  const isDraggingOverTimeline = useIsDraggingOverTimeline();
  const [searchQuery, setSearchQuery] = useState("");
  const { size } = useStore(); // 현재 캔버스 크기 가져오기
  const { user } = useAuthStore(); // 현재 로그인한 사용자 정보

  const {
    videos: s3Videos,
    loading: s3Loading,
    error: s3Error,
    currentPage,
    hasNextPage,
    loadVideos,
    clearVideos,
    refreshVideos
  } = useS3Videos(true); // 편집 화면용이므로 MP4 URL만 가져오기 (HLS 제외)

  // Load S3 videos on component mount and when user changes
  useEffect(() => {
    // 사용자가 변경되면 이전 비디오 목록을 클리어하고 새로 로드
    if (user?.email) {
      clearVideos();
      loadVideos();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user?.email]); // user?.email만 의존성으로 사용하여 사용자 변경 시에만 재실행

  const handleAddVideo = (payload: Partial<IVideo>) => {
    // 현재 캔버스 크기 사용 (동적으로 변경될 수 있음)
    const canvasWidth = size.width;
    const canvasHeight = size.height;

    dispatch(ADD_VIDEO, {
      payload: {
        ...payload,
        details: {
          ...payload.details,
          // 캔버스를 꽉 채우도록 기본 크기/위치 설정
          width: canvasWidth,
          height: canvasHeight,
          left: 0,
          top: 0,
          // crop은 캔버스 영역 기준으로 설정 (추후 필요 시 조정)
          crop: {
            x: 0,
            y: 0,
            width: canvasWidth,
            height: canvasHeight
          }
        }
      },
      options: {
        resourceId: "main",
        scaleMode: "cover" // 기본 추가 시 캔버스를 채우도록
      }
    });
  };

  const handleSearch = async () => {
    // S3는 검색 기능을 지원하지 않으므로 모든 비디오를 다시 로드
    if (!searchQuery.trim()) {
      await loadVideos();
      return;
    }

    // 검색어가 있어도 S3는 검색을 지원하지 않으므로 모든 비디오를 로드
    // TODO: 필요시 클라이언트 사이드 필터링 추가 가능
    await loadVideos();
  };

  const handleKeyPress = (e: React.KeyboardEvent) => {
    if (e.key === "Enter") {
      handleSearch();
    }
  };

  const handleLoadMore = () => {
    // S3는 페이지네이션을 지원하지 않으므로 더 이상 로드할 항목이 없음
    // 필요시 refreshVideos()를 호출하여 새로고침 가능
    if (hasNextPage) {
      refreshVideos();
    }
  };

  const handleClearSearch = () => {
    setSearchQuery("");
    clearVideos();
    loadVideos();
  };

  // Use S3 videos
  const displayVideos = s3Videos;

  return (
    <div className="flex flex-1 flex-col">
      <div className="text-text-primary flex h-12 flex-none items-center px-4 text-sm font-medium">
        내 비디오
      </div>
      <div className="flex items-center gap-2 px-4 pb-4">
        <div className="relative flex-1">
          <Input
            placeholder="내 비디오 검색..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onKeyPress={handleKeyPress}
            className="pr-10"
            disabled={s3Loading}
          />
          <Button
            size="sm"
            variant="ghost"
            className="absolute right-1 top-1/2 h-6 w-6 -translate-y-1/2 p-0"
            onClick={handleSearch}
            disabled={s3Loading}
          >
            {s3Loading ? (
              <Loader2 className="h-3 w-3 animate-spin" />
            ) : (
              <Search className="h-3 w-3" />
            )}
          </Button>
        </div>
        {searchQuery && (
          <Button
            size="sm"
            variant="outline"
            onClick={handleClearSearch}
            disabled={s3Loading}
          >
            Clear
          </Button>
        )}
      </div>

      {s3Error && (
        <div className="px-4 pb-2">
          <div className="text-sm text-red-500 bg-red-50 dark:bg-red-950/20 p-2 rounded">
            {s3Error}
          </div>
        </div>
      )}

      <ScrollArea className="flex-1 lg:max-h-[calc(100%-125px)] max-h-[500px]">
        <div className="masonry-sm px-4">
          {displayVideos.map((video, index) => {
            return (
              <VideoItem
                key={video.id || index}
                video={video}
                shouldDisplayPreview={!isDraggingOverTimeline}
                handleAddImage={handleAddVideo}
              />
            );
          })}
        </div>
        {s3Loading && <ImageLoading message="내 비디오를 불러오는 중..." />}
        {!s3Loading && displayVideos.length === 0 && (
          <div className="flex flex-col items-center justify-center p-8 text-center">
            <div className="text-muted-foreground mb-2">
              업로드된 비디오가 없습니다
            </div>
            <div className="text-sm text-muted-foreground">
              비디오를 업로드하거나 AI로 생성해보세요
            </div>
          </div>
        )}
        {/* Pagination */}
        {hasNextPage && (
          <div className="flex items-center justify-center p-4">
            <Button
              size="sm"
              variant="outline"
              onClick={handleLoadMore}
              disabled={s3Loading}
            >
              {s3Loading ? (
                <>
                  <Loader2 className="h-4 w-4 mr-2 animate-spin" />
                  Loading...
                </>
              ) : (
                "Load More"
              )}
            </Button>
          </div>
        )}
      </ScrollArea>
    </div>
  );
};

const VideoItem = ({
  handleAddImage,
  video,
  shouldDisplayPreview
}: {
  handleAddImage: (payload: Partial<IVideo>) => void;
  video: Partial<IVideo>;
  shouldDisplayPreview: boolean;
}) => {
  const style = React.useMemo(
    () => ({
      backgroundImage: `url(${video.preview})`,
      backgroundSize: "cover",
      width: "80px",
      height: "80px"
    }),
    [video.preview]
  );

  return (
    <Draggable
      data={{
        ...video,
        metadata: {
          previewUrl: video.preview
        }
      }}
      renderCustomPreview={<div style={style} className="draggable" />}
      shouldDisplayPreview={shouldDisplayPreview}
    >
      <div
        onClick={() =>
          handleAddImage({
            id: generateId(),
            details: {
              src: video.details?.src,
              width: video.details?.width || 1920, // 기본값: 1920px
              height: video.details?.height || 1080, // 기본값: 1080px
              duration: (video.details as any)?.duration || 5000,
              fps: (video.details as any)?.fps || 30
            },
            metadata: {
              previewUrl: video.preview
            }
          } as any)
        }
        className="relative flex w-full items-center justify-center overflow-hidden bg-background pb-2 group cursor-pointer"
      >
        <img
          draggable={false}
          src={video.preview}
          className="h-full w-full rounded-md object-cover"
          alt="Video preview"
        />
        {/* Play button overlay */}
        <div className="absolute inset-0 flex items-center justify-center bg-black/20 opacity-0 group-hover:opacity-100 transition-opacity rounded-md">
          <div className="rounded-full p-1">
            <PlusIcon className="h-6 w-6 fill-current" />
          </div>
        </div>
        {/* Duration badge */}
        {(video.details as any)?.duration && (
          <div className="absolute bottom-3 right-2 bg-black/90 text-primary/90 text-xs px-1 py-0.5 rounded">
            {Math.round((video.details as any).duration)}s
          </div>
        )}
      </div>
    </Draggable>
  );
};
