import { Dialog, DialogContent } from "@/components/ui/dialog";
import { useDownloadState } from "./store/use-download-state";
import { Button } from "@/components/ui/button";
import { CircleCheckIcon, XIcon, AlertCircleIcon } from "lucide-react";
import { DialogDescription, DialogTitle } from "@radix-ui/react-dialog";
import { download } from "@/utils/download";

const DownloadProgressModal = () => {
  const { progress, displayProgressModal, output, error, actions } =
    useDownloadState();
  const isCompleted = progress === 100 && !error;
  const hasFailed = !!error;

  const handleDownload = async () => {
    console.log("Download button clicked");
    console.log("Output:", output);

    if (!output?.url) {
      console.error("No output URL available");
      actions.setError("No download URL available");
      return;
    }

    try {
      console.log("Starting download from URL:", output.url);
      await download(output.url, "untitled");
      console.log("Download completed successfully");
    } catch (error) {
      console.error("Download failed:", error);
      actions.setError(error instanceof Error ? error.message : "Download failed");
    }
  };

  const handleClose = () => {
    actions.setDisplayProgressModal(false);
    actions.setError(undefined);
  };

  return (
    <Dialog
      open={displayProgressModal}
      onOpenChange={handleClose}
    >
      <DialogContent className="flex h-[627px] flex-col gap-0 bg-background p-0 sm:max-w-[844px]">
        <DialogTitle className="hidden" />
        <DialogDescription className="hidden" />
        <XIcon
          onClick={handleClose}
          className="absolute right-4 top-5 h-5 w-5 text-zinc-400 hover:cursor-pointer hover:text-zinc-500"
        />
        <div className="flex h-16 items-center border-b px-4 font-medium">
          Download
        </div>
        {hasFailed ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-2 space-y-4">
            <div className="flex flex-col items-center space-y-1 text-center">
              <div className="font-semibold text-red-500">
                <AlertCircleIcon size={48} />
              </div>
              <div className="font-bold">Export Failed</div>
              <div className="text-muted-foreground max-w-md">
                {error}
              </div>
            </div>
            <Button onClick={handleClose} variant="outline">Close</Button>
          </div>
        ) : isCompleted ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-2 space-y-4">
            <div className="flex flex-col items-center space-y-1 text-center">
              <div className="font-semibold">
                <CircleCheckIcon />
              </div>
              <div className="font-bold">Exported</div>
              <div className="text-muted-foreground">
                You can download the video to your device.
              </div>
            </div>
            <Button onClick={handleDownload}>Download</Button>
          </div>
        ) : (
          <div className="flex flex-1 flex-col items-center justify-center gap-4">
            <div className="text-5xl font-semibold">
              {Math.floor(progress)}%
            </div>
            <div className="font-bold">Exporting...</div>
            <div className="text-center text-zinc-500">
              <div>Closing the browser will not cancel the export.</div>
              <div>The video will be saved in your space.</div>
            </div>
            <Button variant={"outline"} onClick={handleClose}>Cancel</Button>
          </div>
        )}
      </DialogContent>
    </Dialog>
  );
};

export default DownloadProgressModal;
