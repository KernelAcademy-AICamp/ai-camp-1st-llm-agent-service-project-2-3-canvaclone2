const PEXELS_API_BASE_URL = "https://api.pexels.com/v1";

interface PexelsPhoto {
  id: number;
  width: number;
  height: number;
  url: string;
  photographer: string;
  photographer_url: string;
  photographer_id: number;
  avg_color: string;
  src: {
    original: string;
    large2x: string;
    large: string;
    medium: string;
    small: string;
    portrait: string;
    landscape: string;
    tiny: string;
  };
  liked: boolean;
  alt: string;
}

interface PexelsSearchResponse {
  total_results: number;
  page: number;
  per_page: number;
  photos: PexelsPhoto[];
  next_page?: string;
  prev_page?: string;
}

interface PexelsCuratedResponse {
  page: number;
  per_page: number;
  photos: PexelsPhoto[];
  next_page?: string;
  prev_page?: string;
}

export interface TransformedPhoto {
  id: string;
  details: {
    src: string;
    width: number;
    height: number;
    photographer: string;
    photographer_url: string;
    alt: string;
  };
  preview: string;
  type: "image";
  metadata: {
    pexels_id: number;
    avg_color: string;
    original_url: string;
  };
}

export interface PexelsImagesResponse {
  photos: TransformedPhoto[];
  total_results: number;
  page: number;
  per_page: number;
  next_page?: string;
  prev_page?: string;
}

export async function getPexelsImages(params: {
  query?: string;
  page?: string;
  per_page?: string;
}): Promise<PexelsImagesResponse> {
  const { query, page = "1", per_page = "20" } = params;

  // Get API key from environment or use backend proxy
  const apiKey = import.meta.env.VITE_PEXELS_API_KEY;

  if (!apiKey) {
    // If no API key, use backend proxy
    const searchParams = new URLSearchParams();
    if (query) searchParams.set("query", query);
    searchParams.set("page", page);
    searchParams.set("per_page", per_page);

    const response = await fetch(`/api/pexels?${searchParams.toString()}`);
    if (!response.ok) {
      throw new Error(`Failed to fetch images: ${response.status}`);
    }
    return response.json();
  }

  try {
    let url: string;

    if (query) {
      url = `${PEXELS_API_BASE_URL}/search?query=${encodeURIComponent(query)}&page=${page}&per_page=${per_page}`;
    } else {
      url = `${PEXELS_API_BASE_URL}/curated?page=${page}&per_page=${per_page}`;
    }

    const response = await fetch(url, {
      headers: {
        Authorization: apiKey
      }
    });

    if (!response.ok) {
      throw new Error(`Pexels API error: ${response.status}`);
    }

    const data: PexelsSearchResponse | PexelsCuratedResponse = await response.json();

    const transformedPhotos: TransformedPhoto[] = data.photos.map((photo) => ({
      id: `pexels_${photo.id}`,
      details: {
        src: photo.src.large2x,
        width: photo.width,
        height: photo.height,
        photographer: photo.photographer,
        photographer_url: photo.photographer_url,
        alt: photo.alt
      },
      preview: photo.src.medium,
      type: "image" as const,
      metadata: {
        pexels_id: photo.id,
        avg_color: photo.avg_color,
        original_url: photo.src.original
      }
    }));

    return {
      photos: transformedPhotos,
      total_results: "total_results" in data ? data.total_results : 0,
      page: data.page,
      per_page: data.per_page,
      next_page: data.next_page,
      prev_page: data.prev_page
    };
  } catch (error) {
    console.error("Pexels API error:", error);
    throw error;
  }
}

