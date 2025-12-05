const PEXELS_API_BASE_URL = "https://api.pexels.com/videos";

interface PexelsVideo {
  id: number;
  width: number;
  height: number;
  url: string;
  image: string;
  duration: number;
  user: {
    id: number;
    name: string;
    url: string;
  };
  video_files: Array<{
    id: number;
    quality: string;
    file_type: string;
    width: number;
    height: number;
    fps: number;
    link: string;
  }>;
  video_pictures: Array<{
    id: number;
    picture: string;
    nr: number;
  }>;
}

interface PexelsVideoSearchResponse {
  total_results: number;
  page: number;
  per_page: number;
  videos: PexelsVideo[];
  next_page?: string;
  prev_page?: string;
}

interface PexelsVideoPopularResponse {
  page: number;
  per_page: number;
  videos: PexelsVideo[];
  next_page?: string;
  prev_page?: string;
}

export interface TransformedVideo {
  id: string;
  details: {
    src: string;
    width: number;
    height: number;
    duration: number;
    fps: number;
  };
  preview: string;
  type: "video";
  metadata: {
    pexels_id: number;
    user: PexelsVideo["user"];
    video_files: PexelsVideo["video_files"];
    video_pictures: PexelsVideo["video_pictures"];
  };
}

export interface PexelsVideosResponse {
  videos: TransformedVideo[];
  total_results: number;
  page: number;
  per_page: number;
  next_page?: string;
  prev_page?: string;
}

export async function getPexelsVideos(params: {
  query?: string;
  page?: string;
  per_page?: string;
}): Promise<PexelsVideosResponse> {
  const { query, page = "1", per_page = "15" } = params;

  const apiKey = import.meta.env.VITE_PEXELS_API_KEY;

  if (!apiKey) {
    const searchParams = new URLSearchParams();
    if (query) searchParams.set("query", query);
    searchParams.set("page", page);
    searchParams.set("per_page", per_page);

    const response = await fetch(`/api/pexels-videos?${searchParams.toString()}`);
    if (!response.ok) {
      throw new Error(`Failed to fetch videos: ${response.status}`);
    }
    return response.json();
  }

  try {
    let url: string;

    if (query) {
      url = `${PEXELS_API_BASE_URL}/search?query=${encodeURIComponent(query)}&page=${page}&per_page=${per_page}`;
    } else {
      url = `${PEXELS_API_BASE_URL}/popular?page=${page}&per_page=${per_page}`;
    }

    const response = await fetch(url, {
      headers: {
        Authorization: apiKey
      }
    });

    if (!response.ok) {
      throw new Error(`Pexels API error: ${response.status}`);
    }

    const data: PexelsVideoSearchResponse | PexelsVideoPopularResponse = await response.json();

    const transformedVideos: TransformedVideo[] = data.videos.map((video) => {
      const videoFile =
        video.video_files.find((file) => file.quality === "hd" || file.quality === "sd") ||
        video.video_files[0];

      const previewPicture = video.video_pictures[0]?.picture || video.image;

      return {
        id: `pexels_video_${video.id}`,
        details: {
          src: videoFile?.link || "",
          width: video.width,
          height: video.height,
          duration: video.duration,
          fps: videoFile?.fps || 30
        },
        preview: previewPicture,
        type: "video" as const,
        metadata: {
          pexels_id: video.id,
          user: video.user,
          video_files: video.video_files,
          video_pictures: video.video_pictures
        }
      };
    });

    return {
      videos: transformedVideos,
      total_results: "total_results" in data ? data.total_results : 0,
      page: data.page,
      per_page: data.per_page,
      next_page: data.next_page,
      prev_page: data.prev_page
    };
  } catch (error) {
    console.error("Pexels Video API error:", error);
    throw error;
  }
}

