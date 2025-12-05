import { ScrollArea } from "@/components/ui/scroll-area";
import { dispatch } from "@designcombo/events";
import { generateId } from "@designcombo/timeline";
import Draggable from "@/components/shared/draggable";
import { IImage } from "@designcombo/types";
import React, { useState, useEffect } from "react";
import { useIsDraggingOverTimeline } from "../hooks/is-dragging-over-timeline";
import { ADD_ITEMS } from "@designcombo/state";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { Search, Loader2 } from "lucide-react";
import { useS3Images } from "@/hooks/use-s3-images";
import { ImageLoading } from "@/components/ui/image-loading";
import { useAuthStore } from "@/store/authStore";

export const Images = () => {
  const isDraggingOverTimeline = useIsDraggingOverTimeline();
  const [searchQuery, setSearchQuery] = useState("");
  const { user } = useAuthStore(); // 현재 로그인한 사용자 정보

  const {
    images: s3Images,
    loading: s3Loading,
    error: s3Error,
    currentPage,
    hasNextPage,
    loadImages,
    clearImages,
    refreshImages
  } = useS3Images();

  // Load S3 images on component mount and when user changes
  useEffect(() => {
    // 사용자가 변경되면 이전 이미지 목록을 클리어하고 새로 로드
    if (user?.email) {
      clearImages();
      loadImages();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user?.email]); // user?.email만 의존성으로 사용하여 사용자 변경 시에만 재실행

  const handleAddImage = (payload: Partial<IImage>) => {
    const id = generateId();
    dispatch(ADD_ITEMS, {
      payload: {
        trackItems: [
          {
            id,
            type: "image",
            display: {
              from: 0,
              to: 5000
            },
            details: {
              src: payload.details?.src
            },
            metadata: {}
          }
        ]
      }
    });
  };

  const handleSearch = async () => {
    // S3는 검색 기능을 지원하지 않으므로 모든 이미지를 다시 로드
    if (!searchQuery.trim()) {
      await loadImages();
      return;
    }

    // 검색어가 있어도 S3는 검색을 지원하지 않으므로 모든 이미지를 로드
    // TODO: 필요시 클라이언트 사이드 필터링 추가 가능
    await loadImages();
  };

  const handleKeyPress = (e: React.KeyboardEvent) => {
    if (e.key === "Enter") {
      handleSearch();
    }
  };

  const handleLoadMore = () => {
    // S3는 페이지네이션을 지원하지 않으므로 더 이상 로드할 항목이 없음
    // 필요시 refreshImages()를 호출하여 새로고침 가능
    if (hasNextPage) {
      refreshImages();
    }
  };

  const handleClearSearch = () => {
    setSearchQuery("");
    clearImages();
    loadImages();
  };

  // Use S3 images
  const displayImages = s3Images;

  return (
    <div className="flex flex-1 flex-col">
      <div className="text-text-primary flex h-12 flex-none items-center px-4 text-sm font-medium">
        Photos
      </div>
      <div className="flex items-center gap-2 px-4 pb-4">
        <div className="relative flex-1">
          <Input
            placeholder="S3에서 이미지 로드 중..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onKeyPress={handleKeyPress}
            className="pr-10"
            disabled={true}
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
          {displayImages.map((image, index) => {
            return (
              <ImageItem
                key={image.id || index}
                image={image}
                shouldDisplayPreview={!isDraggingOverTimeline}
                handleAddImage={handleAddImage}
              />
            );
          })}
        </div>
        {s3Loading && <ImageLoading message="S3에서 이미지를 불러오는 중..." />}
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

const ImageItem = ({
  handleAddImage,
  image,
  shouldDisplayPreview
}: {
  handleAddImage: (payload: Partial<IImage>) => void;
  image: Partial<IImage>;
  shouldDisplayPreview: boolean;
}) => {
  const style = React.useMemo(
    () => ({
      backgroundImage: `url(${image.preview})`,
      backgroundSize: "cover",
      width: "80px",
      height: "80px"
    }),
    [image.preview]
  );

  return (
    <Draggable
      data={image}
      renderCustomPreview={<div style={style} />}
      shouldDisplayPreview={shouldDisplayPreview}
    >
      <div
        onClick={() =>
          handleAddImage({
            id: generateId(),
            details: {
              src: image.details?.src
            }
          } as IImage)
        }
        className="flex w-full items-center justify-center overflow-hidden bg-background pb-2 cursor-pointer"
      >
        <img
          draggable={false}
          src={image.preview}
          className="h-full w-full rounded-md object-cover"
          alt="Visual content"
        />
      </div>
    </Draggable>
  );
};
