import Timeline from "./timeline";
import useStore from "./store/use-store";
import Navbar from "./navbar";
import useTimelineEvents from "./hooks/use-timeline-events";
import Scene from "./scene";
import { SceneRef } from "./scene/scene.types";
import StateManager, { DESIGN_LOAD } from "@designcombo/state";
import { useStateManagerEvents } from "./hooks/use-state-manager-events";
import { useEffect, useRef, useState } from "react";
import {
	ResizableHandle,
	ResizablePanel,
	ResizablePanelGroup,
} from "@/components/ui/resizable";
import { ImperativePanelHandle } from "react-resizable-panels";
import { getCompactFontData, loadFonts } from "./utils/fonts";
import { SECONDARY_FONT, SECONDARY_FONT_URL } from "./constants/constants";
import MenuList from "./menu-list";
import { MenuItem } from "./menu-item";
import { ControlItem } from "./control-item";
import CropModal from "./crop-modal/crop-modal";
import useDataState from "./store/use-data-state";
import { FONTS } from "./data/fonts";
import FloatingControl from "./control-item/floating-controls/floating-control";
import { useSceneStore } from "@/store/use-scene-store";
import { dispatch } from "@designcombo/events";
import MenuListHorizontal from "./menu-list-horizontal";
import { useIsLargeScreen } from "@/hooks/use-media-query";
import { ITrackItem } from "@designcombo/types";
import useLayoutStore from "./store/use-layout-store";
import ControlItemHorizontal from "./control-item-horizontal";
import { design } from "./mock";
import { debounce } from "lodash";

const LOCAL_DESIGN_STORAGE_KEY = "designcombo-editor-draft";
const LOCAL_PROJECT_NAME_KEY = "designcombo-editor-title";
const stateManager = new StateManager({
	size: {
		width: 1080,
		height: 1920,
	},
});

const Editor = ({ tempId, id }: { tempId?: string; id?: string }) => {
	const [projectName, setProjectName] = useState<string>("Untitled video");
	const { scene } = useSceneStore();
	const timelinePanelRef = useRef<ImperativePanelHandle>(null);
	const sceneRef = useRef<SceneRef>(null);
	const { timeline, playerRef } = useStore();
	const { activeIds, trackItemsMap, transitionsMap } = useStore();
	const [loaded, setLoaded] = useState(false);
	const [trackItem, setTrackItem] = useState<ITrackItem | null>(null);
	const latestProjectNameRef = useRef(projectName);
	
	console.log("Editor render", { playerRef, hasPlayerRef: !!playerRef });
	const {
		setTrackItem: setLayoutTrackItem,
		setFloatingControl,
		setLabelControlItem,
		setTypeControlItem,
	} = useLayoutStore();
	const isLargeScreen = useIsLargeScreen();

	useTimelineEvents();
	
	// Initialize StateManager event subscriptions - must be called even if Timeline is not rendered
	useStateManagerEvents(stateManager);

	const { setCompactFonts, setFonts } = useDataState();

	useEffect(() => {
		if (typeof window === "undefined") {
			dispatch(DESIGN_LOAD, { payload: design });
			return;
		}

		try {
			const storedDesign = localStorage.getItem(LOCAL_DESIGN_STORAGE_KEY);
			const storedTitle = localStorage.getItem(LOCAL_PROJECT_NAME_KEY);

			if (storedDesign) {
				const parsedDesign = JSON.parse(storedDesign);
				dispatch(DESIGN_LOAD, { payload: parsedDesign });
				if (storedTitle) {
					setProjectName(storedTitle);
					latestProjectNameRef.current = storedTitle;
				}
				return;
			}
		} catch (error) {
			console.error("로컬 디자인 불러오기 실패", error);
			localStorage.removeItem(LOCAL_DESIGN_STORAGE_KEY);
		}

		// 저장된 상태가 없으면 기본 디자인 로드
		dispatch(DESIGN_LOAD, { payload: design });
	}, []);

	useEffect(() => {
		latestProjectNameRef.current = projectName;
		if (typeof window !== "undefined") {
			localStorage.setItem(LOCAL_PROJECT_NAME_KEY, projectName);
		}
	}, [projectName]);

	useEffect(() => {
		if (typeof window === "undefined") return;

		const saveDraft = debounce((title: string) => {
			const snapshot = stateManager.toJSON();
			localStorage.setItem(
				LOCAL_DESIGN_STORAGE_KEY,
				JSON.stringify(snapshot),
			);
			localStorage.setItem(LOCAL_PROJECT_NAME_KEY, title);
		}, 500);

		const subscription = stateManager.subscribeToState(() => {
			saveDraft(latestProjectNameRef.current);
		});

		return () => {
			subscription.unsubscribe();
			saveDraft.cancel();
		};
	}, []);

	useEffect(() => {
		setCompactFonts(getCompactFontData(FONTS));
		setFonts(FONTS);
	}, []);

	useEffect(() => {
		loadFonts([
			{
				name: SECONDARY_FONT,
				url: SECONDARY_FONT_URL,
			},
		]);
	}, []);

	useEffect(() => {
		const screenHeight = window.innerHeight;
		const desiredHeight = 300;
		const percentage = (desiredHeight / screenHeight) * 100;
		timelinePanelRef.current?.resize(percentage);
	}, []);

	const handleTimelineResize = () => {
		const timelineContainer = document.getElementById("timeline-container");
		if (!timelineContainer) return;

		timeline?.resize(
			{
				height: timelineContainer.clientHeight - 90,
				width: timelineContainer.clientWidth - 40,
			},
			{
				force: true,
			},
		);

		// Trigger zoom recalculation when timeline is resized
		setTimeout(() => {
			sceneRef.current?.recalculateZoom();
		}, 100);
	};

	useEffect(() => {
		const onResize = () => handleTimelineResize();
		window.addEventListener("resize", onResize);
		return () => window.removeEventListener("resize", onResize);
	}, [timeline]);

	useEffect(() => {
		if (activeIds.length === 1) {
			const [id] = activeIds;
			const trackItem = trackItemsMap[id];
			if (trackItem) {
				setTrackItem(trackItem);
				setLayoutTrackItem(trackItem);
			} else console.log(transitionsMap[id]);
		} else {
			setTrackItem(null);
			setLayoutTrackItem(null);
		}
	}, [activeIds, trackItemsMap]);

	useEffect(() => {
		setFloatingControl("");
		setLabelControlItem("");
		setTypeControlItem("");
	}, [isLargeScreen]);

	useEffect(() => {
		setLoaded(true);
	}, []);

	// 페이지 전환 시 레이아웃 재계산 (스크롤바 문제 해결)
	useEffect(() => {
		const recalculateLayout = () => {
			// 브라우저에 레이아웃 재계산을 강제
			void document.body.offsetHeight;
			
			// 스크롤 컨테이너 재계산을 위한 리사이즈 이벤트 발생
			window.dispatchEvent(new Event('resize'));
			
			// 약간의 지연 후 다시 한 번 재계산 (비동기 렌더링 대응)
			setTimeout(() => {
				void document.body.offsetHeight;
				window.dispatchEvent(new Event('resize'));
			}, 100);
		};

		// 컴포넌트 마운트 시 레이아웃 재계산
		recalculateLayout();

		// isLargeScreen 변경 시에도 재계산
		if (isLargeScreen) {
			const timer = setTimeout(() => {
				recalculateLayout();
			}, 200);
			return () => clearTimeout(timer);
		}
	}, [isLargeScreen]);

	return (
		<div className="flex h-screen w-screen flex-col">
			<Navbar
				projectName={projectName}
				user={null}
				stateManager={stateManager}
				setProjectName={setProjectName}
			/>
			<div className="flex flex-1">
				{isLargeScreen && (
					<div className="bg-muted flex flex-none border-r border-border/80 h-[calc(100vh-44px)] overflow-hidden">
						<MenuList />
						<MenuItem />
					</div>
				)}
				<ResizablePanelGroup style={{ flex: 1 }} direction="vertical">
					<ResizablePanel className="relative" defaultSize={70}>
						<FloatingControl />
						<div className="flex h-full flex-1">
							{/* Sidebar only on large screens - conditionally mounted */}

							<div
								style={{
									width: "100%",
									height: "100%",
									position: "relative",
									flex: 1,
									overflow: "hidden",
								}}
							>
								<CropModal />
								<Scene ref={sceneRef} stateManager={stateManager} />
							</div>
						</div>
					</ResizablePanel>
					<ResizableHandle />
					<ResizablePanel
						className="min-h-[50px]"
						ref={timelinePanelRef}
						defaultSize={30}
						onResize={handleTimelineResize}
					>
						{playerRef && <Timeline stateManager={stateManager} />}
					</ResizablePanel>
					{!isLargeScreen && !trackItem && loaded && <MenuListHorizontal />}
					{!isLargeScreen && trackItem && <ControlItemHorizontal />}
				</ResizablePanelGroup>
				<ControlItem />
			</div>
		</div>
	);
};

export default Editor;
