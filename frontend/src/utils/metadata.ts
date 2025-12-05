export interface Metadata {
  title?: string | { template?: string; default?: string };
  description?: string;
  openGraph?: {
    title?: string;
    description?: string;
    url?: string;
    images?: string;
    siteName?: string;
  };
  twitter?: {
    card?: string;
    creator?: string;
    title?: string;
    description?: string;
    images?: string;
  };
  icons?: {
    icon?: string;
  };
}

export function createMetadata(override: Metadata): Metadata {
  return {
    ...override,
    openGraph: {
      title: typeof override.title === "string" ? override.title : override.title?.default,
      description: override.description,
      url: "https://designcombo.dev",
      images: "/banner.png",
      siteName: "Combo",
      ...override.openGraph
    },
    twitter: {
      card: "summary_large_image",
      creator: "@Combo",
      title: typeof override.title === "string" ? override.title : override.title?.default,
      description: override.description,
      images: "/banner.png",
      ...override.twitter
    },
    icons: {
      icon: "/icon.svg"
    }
  };
}

export const baseUrl =
  import.meta.env.DEV
    ? new URL("http://localhost:5173")
    : new URL("https://designcombo.dev");
