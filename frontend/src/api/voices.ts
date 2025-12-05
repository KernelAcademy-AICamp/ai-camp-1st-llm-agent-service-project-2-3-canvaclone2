export interface VoiceSearchParams {
  limit?: number;
  page?: number;
  query?: {
    languages?: string[];
    genders?: string[];
  };
}

export interface Voice {
  id: string;
  name: string;
  language: string;
  gender: string;
  [key: string]: any;
}

export interface VoicesResponse {
  voices: Voice[];
  total: number;
  page: number;
  limit: number;
}

export async function searchVoices(params: VoiceSearchParams = {}): Promise<VoicesResponse> {
  const { limit = 20, page = 1, query = {} } = params;

  try {
    const formattedQuery: any = {};

    if (query.languages && query.languages.length > 0) {
      formattedQuery.languages = query.languages;
    }

    if (query.genders && query.genders.length > 0) {
      formattedQuery.genders = query.genders;
    }

    const response = await fetch("https://dubbing-152153811339.us-central1.run.app/search-voices", {
      method: "POST",
      headers: {
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        limit,
        page,
        query: formattedQuery
      })
    });

    if (!response.ok) {
      throw new Error(`External API responded with status: ${response.status}`);
    }

    const data = await response.json();
    return data;
  } catch (error) {
    console.error("Error fetching voices:", error);
    throw error;
  }
}

