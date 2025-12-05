export const calculateFrames = (
  display: { from: number; to: number },
  fps: number
) => {
  const from = Math.max(0, Math.round((display.from / 1000) * fps));
  const to = Math.max(0, Math.round((display.to / 1000) * fps));
  // durationInFrames는 최소 1 프레임 이상이어야 함
  const durationInFrames = Math.max(1, to - from);
  return { from, durationInFrames };
};
