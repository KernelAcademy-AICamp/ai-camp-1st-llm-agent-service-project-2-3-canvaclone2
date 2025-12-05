import { IAudio } from "@designcombo/types";
import { SequenceItemOptions } from "../base-sequence";
import { Audio as RemotionAudio, Sequence } from "remotion";
import { calculateFrames } from "../../utils/frames";

export default function Audio({
  item,
  options
}: {
  item: IAudio;
  options: SequenceItemOptions;
}) {
  const { details } = item;
  const { fps } = options;

  // src가 없으면 렌더링하지 않음
  if (!details?.src) {
    console.warn("Audio component: src is missing", item);
    return null;
  }

  const playbackRate = item.playbackRate || 1;
  // volume 값이 1 이하면 100으로 보정 (100 기준 시스템)
  let volumeValue = details.volume != null ? details.volume : 100;
  console.log("🔊 Volume before fix:", volumeValue);
  if (volumeValue <= 1 && volumeValue > 0) {
    console.log("🔊 Volume fixed: 1 -> 100");
    volumeValue = 100;
  }
  const volume = volumeValue / 100;
  console.log("🔊 Final volume:", volume);

  // display 범위에서 프레임 계산
  const { from, durationInFrames } = calculateFrames(
    {
      from: item.display.from,
      to: item.display.to
    },
    fps
  );

  const safeDurationInFrames = Math.max(1, Math.round(durationInFrames));

  console.log("🔊 Audio rendering:", {
    id: item.id,
    src: details.src,
    volume,
    "display.from": item.display.from,
    "display.to": item.display.to,
    "calculated from": from,
    "calculated durationInFrames": safeDurationInFrames,
    "실제 재생 시간 (초)": safeDurationInFrames / fps
  });

  // Audio는 AbsoluteFill 없이 Sequence에 직접 렌더링해야 함
  return (
    <Sequence
      key={item.id}
      from={from}
      durationInFrames={safeDurationInFrames}
    >
      <RemotionAudio
        src={details.src}
        volume={volume}
        playbackRate={playbackRate}
      />
    </Sequence>
  );
}
