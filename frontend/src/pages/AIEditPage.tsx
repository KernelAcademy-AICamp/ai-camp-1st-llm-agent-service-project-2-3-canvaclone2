import { useState, useEffect } from "react";
import Editor from "@/features/editor";
import { QueryProvider } from "@/components/query-provider";
import { StoreInitializer, BackgroundUploadRunner } from "@/components/store-initializer";
import { Toaster } from "@/components/ui/sonner";

export default function AIEditPage() {
  // 페이지 마운트 시 레이아웃 강제 재계산 (스크롤바 문제 해결)
  useEffect(() => {
    // 레이아웃 재계산을 위한 강제 리플로우
    const forceReflow = () => {
      // 브라우저에 레이아웃 재계산을 강제
      void document.body.offsetHeight;
      
      // 약간의 지연 후 다시 한 번 재계산 (비동기 렌더링 대응)
      setTimeout(() => {
        void document.body.offsetHeight;
        // 스크롤 컨테이너가 있는 경우 스크롤 위치 재계산
        window.dispatchEvent(new Event('resize'));
      }, 100);
    };

    forceReflow();
  }, []);

  return (
    <QueryProvider>
      <div className="h-screen w-screen overflow-hidden">
        <Editor />
        <StoreInitializer />
        <BackgroundUploadRunner />
        <Toaster />
      </div>
    </QueryProvider>
  );
}

