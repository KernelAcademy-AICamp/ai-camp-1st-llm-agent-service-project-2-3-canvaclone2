import { Button, buttonVariants } from "@/components/ui/button";
import { ADD_TEXT } from "@designcombo/state";
import { dispatch } from "@designcombo/events";
import { useIsDraggingOverTimeline } from "../hooks/is-dragging-over-timeline";
import Draggable from "@/components/shared/draggable";
import { TEXT_ADD_PAYLOAD } from "../constants/payload";
import { cn } from "@/lib/utils";
import { nanoid } from "nanoid";
import useStore from "../store/use-store";

export const Texts = () => {
  const isDraggingOverTimeline = useIsDraggingOverTimeline();
  const { setState, trackItemsMap, trackItemIds } = useStore();

  const handleAddText = () => {
    const payload = { ...TEXT_ADD_PAYLOAD, id: nanoid() };
    console.log("Adding text with payload:", payload);
    
    // Try dispatch first
    dispatch(ADD_TEXT, {
      payload,
      options: {}
    });
    console.log("Dispatched ADD_TEXT event");
    
    // Also directly update store as fallback
    setTimeout(() => {
      const currentState = useStore.getState();
      if (!currentState.trackItemsMap[payload.id]) {
        console.log("ADD_TEXT event not processed, manually adding to store");
        setState({
          trackItemsMap: {
            ...currentState.trackItemsMap,
            [payload.id]: payload
          },
          trackItemIds: [...currentState.trackItemIds, payload.id]
        });
      }
    }, 100);
  };
  
  return (
    <div className="flex flex-1 flex-col">
      <div className="text-text-primary flex h-12 flex-none items-center px-4 text-sm font-medium">
        Text
      </div>
      <div className="flex flex-col gap-2 px-4">
        <Draggable
          data={TEXT_ADD_PAYLOAD}
          renderCustomPreview={
            <Button variant="secondary" className="w-60">
              Add text
            </Button>
          }
          shouldDisplayPreview={!isDraggingOverTimeline}
        >
          <div
            onClick={handleAddText}
            className={cn(
              buttonVariants({ variant: "default" }),
              "cursor-pointer"
            )}
          >
            Add text
          </div>
        </Draggable>
      </div>
    </div>
  );
};
