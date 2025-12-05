import { useEffect, useRef } from "react";
import Composition from "./composition";
import { Player as RemotionPlayer, PlayerRef } from "@remotion/player";
import useStore from "../store/use-store";

const Player = () => {
  const playerRef = useRef<PlayerRef>(null);
  const { setPlayerRef, duration, fps, size, background } = useStore();

  useEffect(() => {
    console.log("Player useEffect: setting playerRef", playerRef);
    if (playerRef.current) {
      setPlayerRef(playerRef as React.RefObject<PlayerRef>);
    } else {
      // RemotionPlayer가 마운트될 때까지 대기
      const checkInterval = setInterval(() => {
        if (playerRef.current) {
          console.log("Player ref is now available, setting playerRef");
          setPlayerRef(playerRef as React.RefObject<PlayerRef>);
          clearInterval(checkInterval);
        }
      }, 100);

      // 5초 후 타임아웃
      setTimeout(() => {
        clearInterval(checkInterval);
      }, 5000);

      return () => clearInterval(checkInterval);
    }
  }, [setPlayerRef]);

  console.log("Player render", { playerRef: playerRef.current, duration, fps, size });

  return (
    <RemotionPlayer
      ref={playerRef}
      component={Composition}
      durationInFrames={Math.round((duration / 1000) * fps) || 1}
      compositionWidth={size.width}
      compositionHeight={size.height}
      className={`h-full w-full bg-[${background.value}]`}
      fps={30}
      overflowVisible
      acknowledgeRemotionLicense
      allowFullscreen
    />
  );
};
export default Player;
