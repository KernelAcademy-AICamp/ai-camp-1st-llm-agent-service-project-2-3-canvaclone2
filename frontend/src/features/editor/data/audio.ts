import { IAudio } from "@designcombo/types";

// ============================================
// 로컬 오디오 파일 (public 폴더에서 로드)
// CORS 문제 없이 재생 가능
// ============================================
export const AUDIOS = [
  {
    id: "local_audio_1",
    details: {
      src: "/test123.mp3"  // public/test123.mp3
    },
    name: "테스트 오디오",
    type: "audio",
    metadata: {
      author: "Local File"
    }
  }
] as Partial<IAudio>[];

// ============================================
// 기존 CDN 오디오 파일 (CORS 문제로 인해 주석 처리)
// CDN에서 Access-Control-Allow-Origin 헤더가 없어서 localhost에서 로드 불가
// ============================================
// export const AUDIOS_CDN = [
//   {
//     id: "xxx0",
//     details: {
//       src: "https://cdn.designcombo.dev/audio/OpenAI%20CEO%20on%20Artificial%20Intelligence%20Changing%20Society.mp3"
//     },
//     name: "Open AI",
//     type: "audio",
//     metadata: {
//       author: "Open AI"
//     }
//   },
//   {
//     id: "xx1",
//     details: {
//       src: "https://cdn.designcombo.dev/audio/Dawn%20of%20change.mp3"
//     },
//     name: "Dawn of change",
//     type: "audio",
//     metadata: {
//       author: "Roman Senyk"
//     }
//   },
//   {
//     id: "xx2",
//     details: {
//       src: "https://cdn.designcombo.dev/audio/Hope.mp3"
//     },
//     name: "Hope",
//     type: "audio",
//     metadata: {
//       author: "Hugo Dujardin"
//     }
//   },
//   {
//     id: "xx3",
//     details: {
//       src: "https://cdn.designcombo.dev/audio/Tenderness.mp3"
//     },
//     name: "Tenderness",
//     type: "audio",
//     metadata: {
//       author: "Benjamin Tissot"
//     }
//   },
//   {
//     id: "xx4",
//     details: {
//       src: "https://cdn.designcombo.dev/audio/Piano%20Moment.mp3"
//     },
//     name: "Piano moment",
//     type: "audio",
//     metadata: {
//       author: "Benjamin Tissot"
//     }
//   }
// ] as Partial<IAudio>[];
