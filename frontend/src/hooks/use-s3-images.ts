import { useState, useCallback } from "react";
import { IImage } from "@designcombo/types";
import { getS3Images, TransformedS3Image } from "@/api/s3-assets";

interface S3Image extends Partial<IImage> {
  metadata?: {
    s3_url: string;
    file_name?: string;
  };
}

interface UseS3ImagesReturn {
  images: S3Image[];
  loading: boolean;
  error: string | null;
  totalResults: number;
  currentPage: number;
  hasNextPage: boolean;
  hasPrevPage: boolean;
  loadImages: () => Promise<void>;
  clearImages: () => void;
  refreshImages: () => Promise<void>;
}

/**
 * Hook for fetching and managing S3 images
 */
export function useS3Images(): UseS3ImagesReturn {
  const [images, setImages] = useState<S3Image[]>([]);
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string | null>(null);
  const [totalResults, setTotalResults] = useState<number>(0);
  const [currentPage, setCurrentPage] = useState<number>(1);
  const [hasNextPage, setHasNextPage] = useState<boolean>(false);
  const [hasPrevPage, setHasPrevPage] = useState<boolean>(false);

  const loadImages = useCallback(async () => {
    setLoading(true);
    setError(null);

    try {
      const response = await getS3Images();
      
      const transformedImages: S3Image[] = response.photos.map((image) => ({
        id: image.id,
        details: image.details,
        preview: image.preview,
        type: "image" as const,
        metadata: image.metadata
      }));

      setImages(transformedImages);
      setTotalResults(response.total_results);
      setCurrentPage(response.page);
      setHasNextPage(false); // S3는 페이지네이션을 지원하지 않으므로 항상 false
      setHasPrevPage(false);
    } catch (err) {
      const errorMessage = err instanceof Error ? err.message : "Failed to fetch S3 images";
      setError(errorMessage);
      console.error("Error loading S3 images:", err);
      setImages([]);
      setTotalResults(0);
    } finally {
      setLoading(false);
    }
  }, []);

  const clearImages = useCallback(() => {
    setImages([]);
    setError(null);
    setTotalResults(0);
    setCurrentPage(1);
    setHasNextPage(false);
    setHasPrevPage(false);
  }, []);

  const refreshImages = useCallback(async () => {
    await loadImages();
  }, [loadImages]);

  return {
    images,
    loading,
    error,
    totalResults,
    currentPage,
    hasNextPage,
    hasPrevPage,
    loadImages,
    clearImages,
    refreshImages
  };
}

