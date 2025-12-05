export const download = async (url: string, filename: string) => {
  try {
    // Try to fetch with credentials for CORS
    const response = await fetch(url, {
      method: 'GET',
      mode: 'cors',
      credentials: 'omit'
    });

    if (!response.ok) {
      throw new Error(`HTTP error! status: ${response.status}`);
    }

    const blob = await response.blob();
    const blobUrl = window.URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = blobUrl;

    // Remove .mp4 from filename if it already exists to prevent duplication
    const cleanFilename = filename.endsWith('.mp4') ? filename.slice(0, -4) : filename;
    link.setAttribute("download", `${cleanFilename}.mp4`);

    document.body.appendChild(link);
    link.click();

    // Cleanup
    setTimeout(() => {
      link.parentNode?.removeChild(link);
      window.URL.revokeObjectURL(blobUrl);
    }, 100);
  } catch (error) {
    console.error("Download error:", error);

    // Fallback: try direct download link (works if CORS is properly configured)
    console.log("Trying fallback download method...");
    const link = document.createElement("a");
    link.href = url;
    link.setAttribute("download", filename.endsWith('.mp4') ? filename : `${filename}.mp4`);
    link.setAttribute("target", "_blank");
    document.body.appendChild(link);
    link.click();

    setTimeout(() => {
      link.parentNode?.removeChild(link);
    }, 100);
  }
};
