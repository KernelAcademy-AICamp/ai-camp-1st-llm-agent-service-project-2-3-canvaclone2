import { IDesign } from "@designcombo/types";
import { create } from "zustand";
interface Output {
  url: string;
  type: string;
}

interface DownloadState {
  projectId: string;
  exporting: boolean;
  exportType: "json" | "mp4";
  progress: number;
  output?: Output;
  payload?: IDesign;
  displayProgressModal: boolean;
  error?: string;
  actions: {
    setProjectId: (projectId: string) => void;
    setExporting: (exporting: boolean) => void;
    setExportType: (exportType: "json" | "mp4") => void;
    setProgress: (progress: number) => void;
    setState: (state: Partial<DownloadState>) => void;
    setOutput: (output: Output) => void;
    startExport: () => void;
    setDisplayProgressModal: (displayProgressModal: boolean) => void;
    setError: (error?: string) => void;
  };
}

const baseUrl =
  import.meta.env.VITE_API_URL ||
  "http://localhost:8080/api";

export const useDownloadState = create<DownloadState>((set, get) => ({
  projectId: "",
  exporting: false,
  exportType: "mp4",
  progress: 0,
  displayProgressModal: false,
  error: undefined,
  actions: {
    setProjectId: (projectId) => set({ projectId }),
    setExporting: (exporting) => set({ exporting }),
    setExportType: (exportType) => set({ exportType }),
    setProgress: (progress) => set({ progress }),
    setState: (state) => set({ ...state }),
    setOutput: (output) => set({ output }),
    setDisplayProgressModal: (displayProgressModal) =>
      set({ displayProgressModal }),
    setError: (error) => set({ error }),
    startExport: async () => {
      try {
        // Set exporting to true at the start
        set({ exporting: true, displayProgressModal: true, error: undefined, progress: 0 });

        // Assume payload to be stored in the state for POST request
        const { payload } = get();

        if (!payload) throw new Error("Payload is not defined");

        // Step 1: POST request to start rendering
        const response = await fetch(`${baseUrl}/render`, {
          method: "POST",
          headers: {
            "Content-Type": "application/json"
          },
          body: JSON.stringify({
            design: payload,
            options: {
              fps: 30,
              size: payload.size,
              format: "mp4",
              // 오디오 포함 옵션
              audio: true
            }
          })
        });

        if (!response.ok) {
          const errorText = await response.text();
          throw new Error(`Failed to submit export request: ${response.status} ${errorText}`);
        }

        const jobInfo = await response.json();
        const jobId = jobInfo.render.id;

        // Step 2 & 3: Polling for status updates
        const checkStatus = async () => {
          try {
            const statusResponse = await fetch(`${baseUrl}/render/${jobId}`, {
              headers: {
                "Content-Type": "application/json"
              }
            });

            if (!statusResponse.ok) {
              throw new Error(`Failed to fetch export status: ${statusResponse.status}`);
            }

            const statusInfo = await statusResponse.json();
            const { status, progress, presignedUrl: url, message } = statusInfo.render;

            set({ progress });

            if (status === "COMPLETED") {
              set({ exporting: false, output: { url, type: get().exportType } });
            } else if (status === "FAILED") {
              throw new Error(message || "Rendering failed");
            } else if (status === "PROCESSING" || status === "PENDING") {
              setTimeout(checkStatus, 2500);
            }
          } catch (error) {
            console.error("Status check error:", error);
            set({
              exporting: false,
              error: error instanceof Error ? error.message : "Failed to check render status"
            });
          }
        };

        checkStatus();
      } catch (error) {
        console.error("Export error:", error);
        set({
          exporting: false,
          error: error instanceof Error ? error.message : "Failed to start export"
        });
      }
    }
  }
}));

