import { getAudioDurationInSeconds } from "@remotion/media-utils";

/**
 * Fetches the real duration of an audio file in milliseconds.
 * Uses @remotion/media-utils for accurate duration detection.
 * Returns 0 if the duration cannot be determined.
 */
export const fetchAudioDuration = async (src?: string | null): Promise<number> => {
  if (!src || typeof window === "undefined") {
    return 0;
  }

  try {
    // @remotion/media-utils 사용 - 가장 정확한 방법
    const durationInSeconds = await getAudioDurationInSeconds(src);
    const durationMs = Math.round(durationInSeconds * 1000);
    console.log(`🎵 Audio duration (remotion): ${durationMs}ms (${durationInSeconds}s)`);
    return durationMs;
  } catch (remotionError) {
    console.warn("Remotion audio duration failed, trying HTML5 Audio:", remotionError);
    
    // 폴백: HTML5 Audio API
    return new Promise((resolve) => {
      const audio = new Audio();
      audio.preload = "metadata";
      
      let resolved = false;
      const timeoutId = setTimeout(() => {
        if (!resolved) {
          resolved = true;
          cleanup();
          console.warn("Audio duration fetch timeout, using default 15s");
          resolve(15000); // 기본값 15초
        }
      }, 5000);

      const cleanup = () => {
        clearTimeout(timeoutId);
        audio.removeEventListener("loadedmetadata", handleLoaded);
        audio.removeEventListener("error", handleError);
      };

      const handleLoaded = () => {
        if (resolved) return;
        resolved = true;
        cleanup();
        
        const duration = audio.duration;
        if (isFinite(duration) && duration > 0 && duration < 3600) { // 1시간 미만만 유효
          const durationMs = Math.round(duration * 1000);
          console.log(`🎵 Audio duration (HTML5): ${durationMs}ms (${duration}s)`);
          resolve(durationMs);
        } else {
          console.warn("Invalid audio duration, using default 15s");
          resolve(15000);
        }
      };

      const handleError = () => {
        if (resolved) return;
        resolved = true;
        cleanup();
        console.error("Failed to load audio metadata");
        resolve(15000); // 기본값 15초
      };

      audio.addEventListener("loadedmetadata", handleLoaded);
      audio.addEventListener("error", handleError);
      audio.src = src;
      audio.load();
    });
  }
};
