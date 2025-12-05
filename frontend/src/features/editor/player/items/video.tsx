import { IVideo } from "@designcombo/types";
import { BaseSequence, SequenceItemOptions } from "../base-sequence";
import { BoxAnim, ContentAnim, MaskAnim } from "@designcombo/animations";
import { calculateContainerStyles, calculateMediaStyles } from "../styles";
import { getAnimations } from "../../utils/get-animations";
import { calculateFrames } from "../../utils/frames";
import { OffthreadVideo } from "remotion";

export const Video = ({
  item,
  options
}: {
  item: IVideo;
  options: SequenceItemOptions;
}) => {
  const { fps, frame } = options;
  const { details, animations } = item;

  // 소스가 없으면 렌더를 건너뛰어 빈 오버레이가 생기지 않도록 함
  if (!details?.src) {
    return null;
  }

  const playbackRate = item.playbackRate || 1;
  const { animationIn, animationOut, animationTimed } = getAnimations(
    animations!,
    item,
    frame,
    fps
  );
  const baseWidth = details?.width ?? options.size?.width ?? 1920;
  const baseHeight = details?.height ?? options.size?.height ?? 1080;
  const canvasWidth = options.size?.width ?? baseWidth;
  const canvasHeight = options.size?.height ?? baseHeight;
  const detailsWithDefaults = {
    ...details,
    width: canvasWidth,
    height: canvasHeight,
    top: 0,
    left: 0
  };

  const crop = details?.crop || {
    x: 0,
    y: 0,
    width: canvasWidth,
    height: canvasHeight
  };
  const { durationInFrames } = calculateFrames(item.display, fps);
  const currentFrame = (frame || 0) - (item.display.from * fps) / 1000;

  // trim 범위를 안전하게 프레임으로 변환
  const startFrame = Math.max(
    0,
    Math.floor(((item.trim?.from ?? 0) / 1000) * fps)
  );
  const endFrame = Math.max(
    startFrame + 1,
    Math.floor(
      ((item.trim?.to ?? (item.display.to ?? (durationInFrames / fps) * 1000)) /
        1000) *
      fps
    )
  );

  const children = (
    <BoxAnim
      style={{
        position: "absolute",
        inset: 0,
        width: "100%",
        height: "100%",
        overflow: "hidden",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        pointerEvents: "auto"
      }}
      animationIn={animationIn}
      animationOut={animationOut}
      frame={currentFrame}
      durationInFrames={durationInFrames}
    >
      <ContentAnim
        animationTimed={animationTimed}
        durationInFrames={durationInFrames}
        frame={currentFrame}
      >
        <MaskAnim
          item={item}
          keyframeAnimations={animationTimed}
          frame={frame || 0}
        >
          <div
            id={`${item.id}-reveal-mask`}
            style={{
              width: "100%",
              height: "100%",
              position: "absolute",
              inset: 0,
              overflow: "hidden",
              pointerEvents: "none",
              display: "flex",
              alignItems: "center",
              justifyContent: "center",
              boxShadow: [
                `0 0 0 ${detailsWithDefaults.borderWidth}px ${detailsWithDefaults.borderColor}`,
                detailsWithDefaults.boxShadow
                  ? `${detailsWithDefaults.boxShadow.x}px ${detailsWithDefaults.boxShadow.y}px ${detailsWithDefaults.boxShadow.blur}px ${detailsWithDefaults.boxShadow.color}`
                  : ""
              ]
                .filter(Boolean)
                .join(", "),
              borderRadius: detailsWithDefaults.borderRadius
                ? `${Math.min(crop.width, crop.height) * ((detailsWithDefaults.borderRadius || 0) / 100)}px`
                : 0
            }}
          >
            <OffthreadVideo
              startFrom={startFrame}
              endAt={endFrame}
              playbackRate={playbackRate}
              src={details.src}
              volume={(details.volume ?? 0) / 100}
              style={{
                width: "100%",
                height: "100%",
                objectFit: "cover",
                objectPosition: "center"
              }}
            />
          </div>
        </MaskAnim>
      </ContentAnim>
    </BoxAnim>
  );

  return BaseSequence({ item, options, children });
};

export default Video;
