import { useState, useCallback, useEffect } from "react";
import { IVideo } from "@designcombo/types";
import { getS3Videos, TransformedS3Video } from "@/api/s3-assets";

interface S3Video extends Partial<IVideo> {
  metadata?: {
    s3_url: string;
    file_name?: string;
  };
}

interface UseS3VideosReturn {
  videos: S3Video[];
  loading: boolean;
  error: string | null;
  totalResults: number;
  currentPage: number;
  hasNextPage: boolean;
  hasPrevPage: boolean;
  loadVideos: () => Promise<void>;
  clearVideos: () => void;
  refreshVideos: () => Promise<void>;
}

/**
 * Hook for fetching and managing S3 videos
 * @param preferMp4 true인 경우 편집용 MP4 URL만 반환 (HLS 제외)
 */
export function useS3Videos(preferMp4: boolean = false): UseS3VideosReturn {
  const [videos, setVideos] = useState<S3Video[]>([]);
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [totalResults, setTotalResults] = useState<number>(0);
  const [currentPage, setCurrentPage] = useState<number>(1);
  const [hasNextPage, setHasNextPage] = useState<boolean>(false);
  const [hasPrevPage, setHasPrevPage] = useState<boolean>(false);

  const loadVideos = useCallback(async () => {
    setLoading(true);
    setError(null);

    try {
      const response = await getS3Videos(preferMp4);

      const transformedVideos: S3Video[] = response.videos.map((video) => ({
        id: video.id,
        details: video.details as any,
        preview: video.preview,
        type: "video" as const,
        metadata: video.metadata
      }));

      setVideos(transformedVideos);
      setTotalResults(response.total_results);
      setCurrentPage(response.page);
      setHasNextPage(false); // S3는 페이지네이션을 지원하지 않으므로 항상 false
      setHasPrevPage(false);
    } catch (err) {
      const errorMessage = err instanceof Error ? err.message : "Failed to fetch S3 videos";
      setError(errorMessage);
      console.error("Error loading S3 videos:", err);
      setVideos([]);
      setTotalResults(0);
    } finally {
      setLoading(false);
    }
  }, [preferMp4]);

  const clearVideos = useCallback(() => {
    setVideos([]);
    setError(null);
    setTotalResults(0);
    setCurrentPage(1);
    setHasNextPage(false);
    setHasPrevPage(false);
  }, []);

  const refreshVideos = useCallback(async () => {
    await loadVideos();
  }, [loadVideos]);

  return {
    videos,
    loading,
    error,
    totalResults,
    currentPage,
    hasNextPage,
    hasPrevPage,
    loadVideos,
    clearVideos,
    refreshVideos
  };
}

