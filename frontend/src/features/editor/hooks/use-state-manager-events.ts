import { useEffect, useCallback, useRef } from "react";
import StateManager from "@designcombo/state";
import useStore from "../store/use-store";
import { IAudio, ITrackItem, IVideo, IText } from "@designcombo/types";
import { audioDataManager } from "../player/lib/audio-data";
import { getSafeCurrentFrame } from "../utils/time";
import { calculateTextHeight } from "../utils/text";
import { dispatch } from "@designcombo/events";
import { EDIT_OBJECT } from "@designcombo/state";
import { fetchAudioDuration } from "../utils/audio-duration";

// Global registry to prevent duplicate subscriptions
const subscriptionRegistry = new WeakMap<StateManager, Set<string>>();

export const useStateManagerEvents = (stateManager: StateManager) => {
  const { setState, playerRef } = useStore();
  const isSubscribedRef = useRef(false);
  const audioDurationCacheRef = useRef<Map<string, number>>(new Map());
  const pendingAudioDurationsRef = useRef<Set<string>>(new Set());

  const AUDIO_PLACEHOLDER_THRESHOLD = 5000;

  const syncAudioDisplayAndDuration = useCallback(
    (items: (ITrackItem & IAudio)[]) => {
      const updates: Record<string, any> = {};

      items.forEach((item) => {
        const start = item.display?.from ?? 0;
        const currentDisplayTo = item.display?.to ?? start;
        const displayDuration = currentDisplayTo - start;
        const existingDuration = item.duration ?? displayDuration;
        const trimFrom = item.trim?.from ?? 0;
        const trimTo = item.trim?.to ?? trimFrom + displayDuration;
        const trimDuration = trimTo - trimFrom;
        const originalDuration =
          (item.details as any)?.originalDuration ?? existingDuration;

        if (!originalDuration || originalDuration <= 0) {
          return;
        }

        const payload: Record<string, any> = {};

        const hasPlaceholderDisplay =
          !displayDuration || displayDuration <= AUDIO_PLACEHOLDER_THRESHOLD;
        if (hasPlaceholderDisplay) {
          const safeDisplay = Math.min(
            originalDuration,
            existingDuration > 0 ? existingDuration : originalDuration
          );
          payload.display = {
            from: start,
            to: start + safeDisplay
          };
          if (!item.duration || item.duration <= AUDIO_PLACEHOLDER_THRESHOLD) {
            payload.duration = safeDisplay;
          }
        }

        const hasPlaceholderTrim =
          !trimDuration || trimDuration <= AUDIO_PLACEHOLDER_THRESHOLD;
        if (hasPlaceholderTrim) {
          const baseDuration =
            payload.duration ??
            (existingDuration > 0 ? existingDuration : originalDuration);
          payload.trim = {
            from: trimFrom,
            to: Math.min(trimFrom + baseDuration, originalDuration)
          };
        }

        if (Object.keys(payload).length > 0) {
          updates[item.id] = payload;
        }
      });

      if (Object.keys(updates).length > 0) {
        dispatch(EDIT_OBJECT, { payload: updates });
      }
    },
    []
  );

  const ensureAudioDurations = useCallback(
    (items: (ITrackItem & IAudio)[]) => {
      items.forEach((item) => {
        const src = (item.details as any)?.src;
        if (!src) {
          return;
        }

        const currentDuration = (item.details as any)?.originalDuration;
        const hasValidDuration =
          typeof currentDuration === "number" && currentDuration > 0;

        if (hasValidDuration) {
          audioDurationCacheRef.current.set(src, currentDuration);
          return;
        }

        const cached = audioDurationCacheRef.current.get(src);
        if (cached) {
          if (!currentDuration || currentDuration !== cached) {
            dispatch(EDIT_OBJECT, {
              payload: {
                [item.id]: {
                  details: {
                    originalDuration: cached
                  }
                }
              }
            });
          }
          return;
        }

        if (pendingAudioDurationsRef.current.has(src)) {
          return;
        }

        pendingAudioDurationsRef.current.add(src);
        fetchAudioDuration(src)
          .then((durationMs) => {
            if (durationMs > 0) {
              audioDurationCacheRef.current.set(src, durationMs);
              dispatch(EDIT_OBJECT, {
                payload: {
                  [item.id]: {
                    details: {
                      originalDuration: durationMs
                    }
                  }
                }
              });
            }
          })
          .catch((error) => {
            console.warn("Failed to fetch audio duration", { src, error });
          })
          .finally(() => {
            pendingAudioDurationsRef.current.delete(src);
          });
      });
    },
    []
  );

  // Handle track item updates
  const handleTrackItemUpdate = useCallback(() => {
    const currentState = stateManager.getState();
    const mergedTrackItemsDeatilsMap = currentState.trackItemsMap;
    const filterTrakcItems = Object.values(mergedTrackItemsDeatilsMap).filter(
      (item) => {
        return item.type === "video" || item.type === "audio";
      }
    );
    
    // Only process audio/video items
    // 주석 처리: 텍스트 추가 시 오디오 데이터 로딩이 실행되어 403 에러 발생
    // 오디오/비디오 추가 시 필요하므로 주석만 처리
    // if (filterTrakcItems.length > 0) {
    //   audioDataManager.setItems(
    //     filterTrakcItems as (ITrackItem & (IVideo | IAudio))[]
    //   );
    //   audioDataManager.validateUpdateItems(
    //     filterTrakcItems as (ITrackItem & (IVideo | IAudio))[]
    //   );
    // }
    const audioItems = filterTrakcItems.filter(
      (item): item is ITrackItem & IAudio => item.type === "audio"
    );
    if (audioItems.length > 0) {
      ensureAudioDurations(audioItems);
      syncAudioDisplayAndDuration(audioItems);
    }

    setState({
      duration: currentState.duration,
      trackItemsMap: currentState.trackItemsMap
    });
  }, [stateManager, setState, ensureAudioDurations, syncAudioDisplayAndDuration]);

  const handleAddRemoveItems = useCallback(() => {
    const currentState = stateManager.getState();
    const previousState = useStore.getState();
    const mergedTrackItemsDeatilsMap = currentState.trackItemsMap;
    
    console.log("handleAddRemoveItems called", {
      trackItemIds: currentState.trackItemIds,
      trackItemsMapKeys: Object.keys(mergedTrackItemsDeatilsMap),
      trackItemsMap: mergedTrackItemsDeatilsMap
    });

    // Only process audio/video items, skip text and other types
    const filterTrakcItems = Object.values(mergedTrackItemsDeatilsMap).filter(
      (item) => {
        return item.type === "video" || item.type === "audio";
      }
    );
    const audioItems = filterTrakcItems.filter(
      (item): item is ITrackItem & IAudio => item.type === "audio"
    );
    if (audioItems.length > 0) {
      ensureAudioDurations(audioItems);
      syncAudioDisplayAndDuration(audioItems);
    }
    
    // Detect newly added items (especially text items) and auto-select them
    const previousTrackItemIds = previousState.trackItemIds || [];
    const newItemIds = currentState.trackItemIds.filter(
      (id) => !previousTrackItemIds.includes(id)
    );
    
    // Auto-select newly added text/image items (but not audio/video)
    const newSelectableItems = newItemIds.filter((id) => {
      const item = currentState.trackItemsMap[id];
      return item && (item.type === "text" || item.type === "image" || item.type === "shape");
    });
    
    console.log("handleAddRemoveItems: before setState", {
      trackItemIdsLength: currentState.trackItemIds.length,
      trackItemsMapKeysLength: Object.keys(currentState.trackItemsMap).length,
      lastItemId: currentState.trackItemIds[currentState.trackItemIds.length - 1],
      lastItemType: currentState.trackItemsMap[currentState.trackItemIds[currentState.trackItemIds.length - 1]]?.type,
      newItemIds,
      newSelectableItems
    });
    
    // Calculate and update height for newly added text items
    const textItemsToUpdate: Record<string, { details: { height: number } }> = {};
    newSelectableItems.forEach((id) => {
      const item = currentState.trackItemsMap[id];
      if (item && item.type === "text") {
        const textItem = item as IText;
        // Always calculate height for text items to ensure it matches content
        const calculatedHeight = calculateTextHeight({
          family: textItem.details.fontFamily || "Arial",
          fontSize: typeof textItem.details.fontSize === "number" 
            ? `${textItem.details.fontSize}px` 
            : (textItem.details.fontSize || "16px"),
          fontWeight: textItem.details.fontWeight || "normal",
          letterSpacing: textItem.details.letterSpacing || "normal",
          lineHeight: textItem.details.lineHeight || "normal",
          text: textItem.details.text || "",
          textShadow: textItem.details.boxShadow
            ? `${textItem.details.boxShadow.x}px ${textItem.details.boxShadow.y}px ${textItem.details.boxShadow.blur}px ${textItem.details.boxShadow.color}`
            : "",
          webkitTextStroke: `${textItem.details.borderWidth || 0}px ${textItem.details.borderColor || "#000000"}`,
          width: textItem.details.width ? `${textItem.details.width}px` : "100%",
          textTransform: textItem.details.textTransform || "none",
          id: id
        });
        
        if (calculatedHeight > 0) {
          textItemsToUpdate[id] = { details: { height: calculatedHeight } };
        }
      }
    });
    
    // Update text item heights if any were calculated
    if (Object.keys(textItemsToUpdate).length > 0) {
      dispatch(EDIT_OBJECT, {
        payload: textItemsToUpdate
      });
      
      // Also update after a short delay to measure actual DOM height (more accurate)
      setTimeout(() => {
        Object.keys(textItemsToUpdate).forEach((id) => {
          const textElement = document.querySelector(`[data-text-id="${id}"]`) as HTMLDivElement;
          if (textElement) {
            const containerElement = document.querySelector(`.id-${id}`) as HTMLDivElement;
            if (containerElement) {
              const actualHeight = textElement.scrollHeight || textElement.clientHeight;
              if (actualHeight > 0 && actualHeight !== textItemsToUpdate[id].details.height) {
                dispatch(EDIT_OBJECT, {
                  payload: {
                    [id]: {
                      details: {
                        height: actualHeight
                      }
                    }
                  }
                });
              }
            }
          }
        });
      }, 200);
    }
    
    // Update state with new items and auto-select them
    setState({
      trackItemsMap: currentState.trackItemsMap,
      trackItemIds: currentState.trackItemIds,
      tracks: currentState.tracks,
      activeIds: newSelectableItems.length > 0 ? newSelectableItems : currentState.activeIds
    });
    
    // Also update StateManager's activeIds if we have new selectable items
    if (newSelectableItems.length > 0) {
      stateManager.updateState(
        {
          activeIds: newSelectableItems
        },
        {
          updateHistory: false,
          kind: "layer:selection"
        }
      );
    }
    
    console.log("handleAddRemoveItems: setState called");
    
    // Force Remotion Player to re-render by seeking to current frame
    if (playerRef?.current) {
      const currentFrame = getSafeCurrentFrame(playerRef);
      playerRef.current.seekTo(currentFrame);
    }
  }, [stateManager, setState, playerRef, ensureAudioDurations, syncAudioDisplayAndDuration]);

  const handleUpdateItemDetails = useCallback(() => {
    const currentState = stateManager.getState();
    setState({
      trackItemsMap: currentState.trackItemsMap
    });
  }, [stateManager, setState]);

  useEffect(() => {
    console.log("useStateManagerEvents", stateManager);
    // Check if we already have subscriptions for this stateManager
    if (!subscriptionRegistry.has(stateManager)) {
      subscriptionRegistry.set(stateManager, new Set());
    }

    const registry = subscriptionRegistry.get(stateManager);
    if (!registry) return;
    const hookId = "useStateManagerEvents";

    // Prevent duplicate subscriptions
    if (registry.has(hookId)) {
      return;
    }

    registry.add(hookId);
    isSubscribedRef.current = true;

    // Subscribe to state update details
    const resizeDesignSubscription = stateManager.subscribeToUpdateStateDetails(
      (newState) => {
        setState(newState);
      }
    );

    // Subscribe to scale changes
    const scaleSubscription = stateManager.subscribeToScale((newState) => {
      setState(newState);
    });

    // Subscribe to general state changes
    const tracksSubscription = stateManager.subscribeToState((newState) => {
      console.log("subscribeToState called", {
        trackItemIds: newState.trackItemIds,
        trackItemsMapKeys: Object.keys(newState.trackItemsMap || {})
      });
      setState(newState);
    });

    // Subscribe to duration changes
    const durationSubscription = stateManager.subscribeToDuration(
      (newState) => {
        setState(newState);
      }
    );

    // Subscribe to track item updates
    const updateTrackItemsMap = stateManager.subscribeToUpdateTrackItem(
      handleTrackItemUpdate
    );

    // Subscribe to add/remove items
    const itemsDetailsSubscription =
      stateManager.subscribeToAddOrRemoveItems(handleAddRemoveItems);

    // Subscribe to item details updates
    const updateItemDetailsSubscription =
      stateManager.subscribeToUpdateItemDetails(handleUpdateItemDetails);

    // Cleanup function to unsubscribe from all events
    return () => {
      if (isSubscribedRef.current) {
        scaleSubscription.unsubscribe();
        tracksSubscription.unsubscribe();
        durationSubscription.unsubscribe();
        itemsDetailsSubscription.unsubscribe();
        updateTrackItemsMap.unsubscribe();
        updateItemDetailsSubscription.unsubscribe();
        resizeDesignSubscription.unsubscribe();

        // Remove from registry
        registry.delete(hookId);
        isSubscribedRef.current = false;
      }
    };
  }, [
    stateManager,
    setState,
    handleTrackItemUpdate,
    handleAddRemoveItems,
    handleUpdateItemDetails
  ]);
};
