import { IVideo, IImage } from "@designcombo/types";
import api from "@/lib/api";

export interface S3FileResponse {
  files: string[] | S3VideoFileInfo[];
  count: number;
  resourceType: string;
}

export interface S3VideoFileInfo {
  url: string;
  thumbnail?: string;
  id: number;
  duration?: number;
  width?: number;
  height?: number;
}

export interface TransformedS3Video {
  id: string;
  details: {
    src: string;
    width?: number;
    height?: number;
    duration?: number;
    fps?: number;
  };
  preview: string;
  type: "video";
  metadata?: {
    s3_url: string;
    file_name?: string;
  };
}

export interface TransformedS3Image {
  id: string;
  details: {
    src: string;
    width?: number;
    height?: number;
  };
  preview: string;
  type: "image";
  metadata?: {
    s3_url: string;
    file_name?: string;
  };
}

export interface S3VideosResponse {
  videos: TransformedS3Video[];
  total_results: number;
  page: number;
  per_page: number;
}

export interface S3ImagesResponse {
  photos: TransformedS3Image[];
  total_results: number;
  page: number;
  per_page: number;
}

/**
 * S3에서 비디오 목록 가져오기
 * @param preferMp4 true인 경우 편집용 MP4 URL만 반환 (HLS 제외)
 */
export async function getS3Videos(preferMp4: boolean = false): Promise<S3VideosResponse> {
  try {
    const url = preferMp4
      ? "/assets/s3-list?mode=video&preferMp4=true"
      : "/assets/s3-list?mode=video";

    const response = await api.get<S3FileResponse>(url);

    if (!response.data) {
      return {
        videos: [],
        total_results: 0,
        page: 1,
        per_page: 15
      };
    }

    const data = response.data;
    const files = data.files || [];

    // 비디오의 경우 객체 배열, 이미지의 경우 문자열 배열
    const transformedVideos: TransformedS3Video[] = files.map((file, index) => {
      // 객체인 경우 (비디오)
      if (typeof file === 'object' && 'url' in file) {
        const videoFile = file as S3VideoFileInfo;
        const fileName = videoFile.url.substring(videoFile.url.lastIndexOf("/") + 1);
        
        return {
          id: `s3_video_${videoFile.id || index}`,
          details: {
            src: videoFile.url,
            width: videoFile.width,
            height: videoFile.height,
            duration: videoFile.duration,
            fps: 30 // 기본값
          },
          // 썸네일 URL 사용 (없으면 비디오 URL fallback)
          preview: videoFile.thumbnail || videoFile.url,
          type: "video" as const,
          metadata: {
            s3_url: videoFile.url,
            file_name: fileName
          }
        };
      } else {
        // 문자열인 경우 (레거시 호환성)
        const url = file as string;
        const fileName = url.substring(url.lastIndexOf("/") + 1);
        const fileId = fileName.substring(0, fileName.lastIndexOf(".")) || fileName;

        return {
          id: `s3_video_${fileId}_${index}`,
          details: {
            src: url,
            width: undefined,
            height: undefined,
            duration: undefined,
            fps: 30 // 기본값
          },
          // 비디오의 경우 썸네일이 없으면 동일한 URL을 preview로 사용
          preview: url,
          type: "video" as const,
          metadata: {
            s3_url: url,
            file_name: fileName
          }
        };
      }
    });

    return {
      videos: transformedVideos,
      total_results: transformedVideos.length,
      page: 1,
      per_page: transformedVideos.length
    };
  } catch (error) {
    console.error("S3 Video API error:", error);
    // 에러 발생 시 빈 목록 반환
    return {
      videos: [],
      total_results: 0,
      page: 1,
      per_page: 15
    };
  }
}

/**
 * S3에서 이미지 목록 가져오기
 */
export async function getS3Images(): Promise<S3ImagesResponse> {
  try {
    const response = await api.get<S3FileResponse>("/assets/s3-list?mode=image");

    if (!response.data) {
      return {
        photos: [],
        total_results: 0,
        page: 1,
        per_page: 20
      };
    }

    const data = response.data;
    const fileUrls = data.files || [];

    // S3 URL을 이미지 형식으로 변환
    const transformedImages: TransformedS3Image[] = fileUrls.map((url, index) => {
      // 파일명 추출 (URL에서 마지막 부분)
      const fileName = url.substring(url.lastIndexOf("/") + 1);
      // 파일명에서 ID 생성 (확장자 제거)
      const fileId = fileName.substring(0, fileName.lastIndexOf(".")) || fileName;

      return {
        id: `s3_image_${fileId}_${index}`,
        details: {
          src: url,
          // 이미지 메타데이터는 실제 파일을 로드해야 알 수 있으므로 옵셔널
          width: undefined,
          height: undefined
        },
        // 이미지의 경우 동일한 URL을 preview로 사용
        preview: url,
        type: "image" as const,
        metadata: {
          s3_url: url,
          file_name: fileName
        }
      };
    });

    return {
      photos: transformedImages,
      total_results: transformedImages.length,
      page: 1,
      per_page: transformedImages.length
    };
  } catch (error) {
    console.error("S3 Image API error:", error);
    // 에러 발생 시 빈 목록 반환
    return {
      photos: [],
      total_results: 0,
      page: 1,
      per_page: 20
    };
  }
}

