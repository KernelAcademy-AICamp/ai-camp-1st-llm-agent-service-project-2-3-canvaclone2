package com.bbanana.service;

import com.bbanana.entity.RenderJob;
import com.bbanana.repository.RenderJobRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class RenderService {

    private final RenderJobRepository renderJobRepository;
    private final S3Client s3Client;
    private final ObjectMapper objectMapper;

    @Value("${aws.s3.bucket-name}")
    private String bucketName;

    @Value("${aws.cloudfront.domain}")
    private String cloudfrontDomain;

    public RenderJob createRenderJob(Map<String, Object> design, Integer width, Integer height, Integer fps) {
        RenderJob job = new RenderJob();
        job.setJobId(UUID.randomUUID().toString());
        job.setStatus("PENDING");
        job.setProgress(0);
        job.setWidth(width);
        job.setHeight(height);
        job.setFps(fps);

        try {
            job.setDesignJson(objectMapper.writeValueAsString(design));
        } catch (Exception e) {
            log.error("Failed to serialize design JSON", e);
            throw new RuntimeException("Failed to serialize design JSON", e);
        }

        return renderJobRepository.save(job);
    }

    public Optional<RenderJob> getRenderJob(String jobId) {
        return renderJobRepository.findByJobId(jobId);
    }

    @Async
    public void processRenderJob(String jobId) {
        Optional<RenderJob> optionalJob = renderJobRepository.findByJobId(jobId);
        if (optionalJob.isEmpty()) {
            log.error("Render job not found: {}", jobId);
            return;
        }

        RenderJob job = optionalJob.get();
        job.setStatus("PROCESSING");
        job.setProgress(10);
        renderJobRepository.save(job);

        Path tempDir = null;
        try {
            // 임시 디렉토리 생성
            tempDir = Files.createTempDirectory("render_" + jobId);
            log.info("Created temp directory: {}", tempDir);

            // 디자인 JSON 파싱
            Map<String, Object> design = objectMapper.readValue(job.getDesignJson(), Map.class);

            job.setProgress(20);
            renderJobRepository.save(job);

            // 비디오 레이어 추출 및 다운로드
            List<VideoLayer> videoLayers = extractVideoLayers(design, tempDir);

            if (videoLayers.isEmpty()) {
                throw new RuntimeException("No video layers found in design");
            }

            // 오디오 레이어 추출
            List<AudioLayer> audioLayers = extractAudioLayers(design, tempDir);

            // 텍스트 레이어 추출
            List<TextLayer> textLayers = extractTextLayers(design, tempDir);

            job.setProgress(40);
            renderJobRepository.save(job);

            // FFmpeg로 비디오 합성 (오디오 및 텍스트 포함)
            Path outputPath = renderVideo(videoLayers, audioLayers, textLayers, tempDir, job.getWidth(),
                    job.getHeight(), job.getFps());

            job.setProgress(80);
            renderJobRepository.save(job);

            // S3에 업로드
            String s3Key = uploadToS3(outputPath, jobId);
            String outputUrl = "https://" + cloudfrontDomain + "/" + s3Key;

            job.setStatus("COMPLETED");
            job.setProgress(100);
            job.setOutputUrl(outputUrl);
            job.setS3Key(s3Key);
            job.setCompletedAt(LocalDateTime.now());
            renderJobRepository.save(job);

            log.info("Render job completed: {}", jobId);

        } catch (Exception e) {
            log.error("Failed to process render job: {}", jobId, e);
            job.setStatus("FAILED");
            job.setErrorMessage(e.getMessage());
            renderJobRepository.save(job);
        } finally {
            // 임시 파일 정리
            if (tempDir != null) {
                try {
                    deleteDirectory(tempDir.toFile());
                } catch (Exception e) {
                    log.error("Failed to delete temp directory: {}", tempDir, e);
                }
            }
        }
    }

    private List<VideoLayer> extractVideoLayers(Map<String, Object> design, Path tempDir) throws Exception {
        List<VideoLayer> layers = new ArrayList<>();

        // trackItemsMap에서 비디오 레이어 추출
        Map<String, Object> trackItemsMap = (Map<String, Object>) design.get("trackItemsMap");
        if (trackItemsMap == null) {
            return layers;
        }

        for (Map.Entry<String, Object> entry : trackItemsMap.entrySet()) {
            Map<String, Object> item = (Map<String, Object>) entry.getValue();
            String type = (String) item.get("type");

            if ("video".equals(type) || "image".equals(type)) {
                Map<String, Object> details = (Map<String, Object>) item.get("details");
                Map<String, Object> display = (Map<String, Object>) item.get("display");

                if (details != null && display != null) {
                    String src = (String) details.get("src");
                    // Safely convert Number to Integer (handles both Integer and Double from JSON)
                    Integer from = convertToInteger(display.get("from"));
                    Integer to = convertToInteger(display.get("to"));

                    if (src != null && from != null && to != null) {
                        VideoLayer layer = new VideoLayer();
                        layer.setSrc(src);
                        layer.setStartTime(from / 1000.0); // ms to seconds
                        layer.setDuration((to - from) / 1000.0);
                        layer.setType(type);
                        layer.setDetails(details);
                        layers.add(layer);

                        log.info("Found {} layer: {} ({}s - {}s)", type, src, layer.getStartTime(),
                                layer.getStartTime() + layer.getDuration());
                    }
                }
            }
        }

        // 시작 시간 순으로 정렬
        layers.sort(Comparator.comparing(VideoLayer::getStartTime));

        return layers;
    }

    private List<TextLayer> extractTextLayers(Map<String, Object> design, Path tempDir) throws Exception {
        List<TextLayer> textLayers = new ArrayList<>();

        // trackItemsMap에서 텍스트 레이어 추출
        Map<String, Object> trackItemsMap = (Map<String, Object>) design.get("trackItemsMap");
        if (trackItemsMap == null) {
            return textLayers;
        }

        for (Map.Entry<String, Object> entry : trackItemsMap.entrySet()) {
            Map<String, Object> item = (Map<String, Object>) entry.getValue();
            String type = (String) item.get("type");

            if ("text".equals(type)) {
                Map<String, Object> details = (Map<String, Object>) item.get("details");
                Map<String, Object> display = (Map<String, Object>) item.get("display");

                if (details != null && display != null) {
                    String text = (String) details.get("text");
                    Integer from = convertToInteger(display.get("from"));
                    Integer to = convertToInteger(display.get("to"));

                    if (text != null && !text.isEmpty() && from != null && to != null) {
                        TextLayer textLayer = new TextLayer();
                        textLayer.setText(text);
                        textLayer.setStartTime(from / 1000.0); // ms to seconds
                        textLayer.setDuration((to - from) / 1000.0);
                        textLayer.setDetails(details);
                        textLayers.add(textLayer);

                        log.info("Found text layer: '{}' ({}s - {}s)", text, textLayer.getStartTime(),
                                textLayer.getStartTime() + textLayer.getDuration());
                    }
                }
            }
        }

        // 시작 시간 순으로 정렬
        textLayers.sort(Comparator.comparing(TextLayer::getStartTime));

        return textLayers;
    }

    private List<AudioLayer> extractAudioLayers(Map<String, Object> design, Path tempDir) throws Exception {
        List<AudioLayer> audioLayers = new ArrayList<>();

        // trackItemsMap에서 오디오 레이어 추출
        Map<String, Object> trackItemsMap = (Map<String, Object>) design.get("trackItemsMap");
        if (trackItemsMap == null) {
            return audioLayers;
        }

        for (Map.Entry<String, Object> entry : trackItemsMap.entrySet()) {
            Map<String, Object> item = (Map<String, Object>) entry.getValue();
            String type = (String) item.get("type");

            if ("audio".equals(type)) {
                Map<String, Object> details = (Map<String, Object>) item.get("details");
                Map<String, Object> display = (Map<String, Object>) item.get("display");

                if (details != null && display != null) {
                    String src = (String) details.get("src");
                    Integer from = convertToInteger(display.get("from"));
                    Integer to = convertToInteger(display.get("to"));
                    Double volume = convertToDouble(details.get("volume"));
                    Double playbackRate = convertToDouble(item.get("playbackRate"));

                    if (src != null && from != null && to != null) {
                        AudioLayer audioLayer = new AudioLayer();
                        audioLayer.setSrc(src);
                        audioLayer.setStartTime(from / 1000.0); // ms to seconds
                        audioLayer.setDuration((to - from) / 1000.0);
                        audioLayer.setVolume(volume != null ? volume / 100.0 : 1.0); // 0-100 to 0-1
                        audioLayer.setPlaybackRate(playbackRate != null ? playbackRate : 1.0);
                        audioLayers.add(audioLayer);

                        log.info("Found audio layer: {} ({}s - {}s, volume: {}, playbackRate: {})",
                                src, audioLayer.getStartTime(),
                                audioLayer.getStartTime() + audioLayer.getDuration(),
                                audioLayer.getVolume(), audioLayer.getPlaybackRate());
                    }
                }
            }
        }

        // 시작 시간 순으로 정렬
        audioLayers.sort(Comparator.comparing(AudioLayer::getStartTime));

        return audioLayers;
    }

    private Path renderVideo(List<VideoLayer> layers, List<AudioLayer> audioLayers, List<TextLayer> textLayers,
            Path tempDir, Integer width, Integer height, Integer fps)
            throws Exception {
        Path outputPath = tempDir.resolve("output.mp4");

        // FFmpeg 필터 복합 생성
        StringBuilder filterComplex = new StringBuilder();
        List<String> inputs = new ArrayList<>();

        // 각 레이어에 대한 입력 추가
        for (int i = 0; i < layers.size(); i++) {
            VideoLayer layer = layers.get(i);
            inputs.add("-i");
            inputs.add(layer.getSrc());

            // 각 입력을 스케일링하고 타이밍 조정
            filterComplex.append(String.format("[%d:v]scale=%d:%d,setpts=PTS-STARTPTS+%.3f/TB[v%d];",
                    i, width, height, layer.getStartTime(), i));
        }

        // 모든 비디오 레이어를 오버레이
        String videoOutputLabel;
        if (layers.size() == 1) {
            // 단일 레이어인 경우 [v0]을 [vout]으로 사용
            // 텍스트 필터를 위해 일관된 라벨 사용
            videoOutputLabel = "vout";
            filterComplex.append("[v0]null[vout]");
        } else if (layers.size() == 2) {
            videoOutputLabel = "vout";
            filterComplex.append("[v0][v1]overlay[vout]");
        } else {
            videoOutputLabel = "vout";
            filterComplex.append("[v0][v1]overlay[tmp1];");
            for (int i = 2; i < layers.size(); i++) {
                if (i == layers.size() - 1) {
                    filterComplex.append(String.format("[tmp%d][v%d]overlay[vout]", i - 1, i));
                } else {
                    filterComplex.append(String.format("[tmp%d][v%d]overlay[tmp%d];", i - 1, i, i));
                }
            }
        }

        // 오디오 입력 추가
        int audioInputStartIndex = layers.size();
        for (AudioLayer audioLayer : audioLayers) {
            inputs.add("-i");
            inputs.add(audioLayer.getSrc());
        }

        // 오디오 필터 생성
        StringBuilder audioFilter = new StringBuilder();
        List<String> audioStreamLabels = new ArrayList<>();
        String audioOutputLabel = null;

        if (!audioLayers.isEmpty()) {
            for (int i = 0; i < audioLayers.size(); i++) {
                AudioLayer audioLayer = audioLayers.get(i);
                int inputIndex = audioInputStartIndex + i;
                String audioLabel = String.format("a%d", i);

                // 오디오 필터: 타이밍 조정, 볼륨 조정, 재생 속도 조정
                // adelay는 밀리초 단위, atempo는 재생 속도 (1.0 = 정상 속도)
                double delayMs = audioLayer.getStartTime() * 1000;
                double tempo = audioLayer.getPlaybackRate();
                double volume = audioLayer.getVolume();

                // adelay가 0보다 작으면 0으로 설정
                if (delayMs < 0) {
                    delayMs = 0;
                }

                // 필터 체인 구성
                List<String> filterParts = new ArrayList<>();

                // 지연 시간 적용 (0보다 크면)
                if (delayMs > 0) {
                    filterParts.add(String.format("adelay=%.0f|%.0f", delayMs, delayMs));
                }

                // 재생 속도 조정 (1.0이 아니면)
                if (Math.abs(tempo - 1.0) > 0.01) {
                    filterParts.add(String.format("atempo=%.2f", tempo));
                }

                // 볼륨 조정 (1.0이 아니면)
                if (Math.abs(volume - 1.0) > 0.01) {
                    filterParts.add(String.format("volume=%.2f", volume));
                }

                // 필터가 없으면 asetpts=PTS-STARTPTS만 적용
                if (filterParts.isEmpty()) {
                    filterParts.add("asetpts=PTS-STARTPTS");
                }

                // 필터 체인 조합
                String filterChain = String.join(",", filterParts);
                audioFilter.append(String.format("[%d:a]%s[%s];", inputIndex, filterChain, audioLabel));
                audioStreamLabels.add(audioLabel);
            }

            // 모든 오디오를 믹싱
            if (audioStreamLabels.size() == 1) {
                audioOutputLabel = audioStreamLabels.get(0);
            } else {
                StringBuilder mixInputs = new StringBuilder();
                for (String label : audioStreamLabels) {
                    mixInputs.append("[").append(label).append("]");
                }
                audioFilter.append(mixInputs)
                        .append("amix=inputs=")
                        .append(audioStreamLabels.size())
                        .append(":duration=longest[aout]");
                audioOutputLabel = "aout";
            }
        }

        if (!audioLayers.isEmpty() && audioOutputLabel == null && !audioStreamLabels.isEmpty()) {
            audioOutputLabel = audioStreamLabels.get(0);
        }

        // 텍스트 레이어를 비디오에 오버레이
        String videoWithTextLabel = videoOutputLabel;
        if (!textLayers.isEmpty()) {
            // 필터 복합체에 세미콜론 추가
            if (!filterComplex.toString().endsWith(";")) {
                filterComplex.append(";");
            }

            String currentInputLabel = videoOutputLabel;
            for (int i = 0; i < textLayers.size(); i++) {
                TextLayer textLayer = textLayers.get(i);
                String nextLabel = (i == textLayers.size() - 1) ? "vtext" : "vtext" + i;
                String drawtextFilter = buildDrawtextFilter(textLayer, width, height, currentInputLabel, nextLabel);

                filterComplex.append(drawtextFilter);
                if (i < textLayers.size() - 1) {
                    filterComplex.append(";");
                }
                currentInputLabel = nextLabel;
            }
            videoWithTextLabel = "vtext";
        }

        // 전체 필터 복합 구성
        String finalFilterComplex = filterComplex.toString();
        if (!audioLayers.isEmpty() && audioFilter.length() > 0) {
            if (!finalFilterComplex.endsWith(";")) {
                finalFilterComplex += ";";
            }
            finalFilterComplex += audioFilter;
        }

        // FFmpeg 명령어 구성
        List<String> command = new ArrayList<>();
        command.add("ffmpeg");
        command.add("-y"); // 덮어쓰기
        command.addAll(inputs);
        command.add("-filter_complex");
        command.add(finalFilterComplex);

        // 비디오 매핑 (필터 출력 사용)
        command.add("-map");
        command.add("[" + videoWithTextLabel + "]");

        // 오디오 매핑
        if (!audioLayers.isEmpty() && audioOutputLabel != null) {
            command.add("-map");
            command.add("[" + audioOutputLabel + "]");
        }

        command.add("-r");
        command.add(String.valueOf(fps));
        command.add("-c:v");
        command.add("libx264");
        command.add("-preset");
        command.add("medium");
        command.add("-crf");
        command.add("23");
        command.add("-pix_fmt");
        command.add("yuv420p");
        if (!audioLayers.isEmpty()) {
            command.add("-c:a");
            command.add("aac");
            command.add("-b:a");
            command.add("192k");
        }
        command.add("-shortest"); // 가장 짧은 스트림에 맞춤
        command.add(outputPath.toString());

        log.info("FFmpeg command: {}", String.join(" ", command));

        // FFmpeg 실행
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);
        Process process = pb.start();

        // 출력 로깅
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                log.debug("FFmpeg: {}", line);
            }
        }

        boolean finished = process.waitFor(5, TimeUnit.MINUTES);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("FFmpeg process timeout");
        }

        if (process.exitValue() != 0) {
            throw new RuntimeException("FFmpeg process failed with exit code: " + process.exitValue());
        }

        if (!Files.exists(outputPath)) {
            throw new RuntimeException("Output file not created");
        }

        log.info("Video rendered successfully: {}", outputPath);
        return outputPath;
    }

    private String uploadToS3(Path filePath, String jobId) throws Exception {
        String s3Key = "renders/" + jobId + ".mp4";

        PutObjectRequest putRequest = PutObjectRequest.builder()
                .bucket(bucketName)
                .key(s3Key)
                .contentType("video/mp4")
                .build();

        s3Client.putObject(putRequest, filePath);

        log.info("Uploaded to S3: {}", s3Key);
        return s3Key;
    }

    private void deleteDirectory(File directory) {
        if (directory.exists()) {
            File[] files = directory.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        deleteDirectory(file);
                    } else {
                        file.delete();
                    }
                }
            }
            directory.delete();
        }
    }

    /**
     * Safely converts an Object to Integer.
     * Handles both Integer and Double types from JSON parsing.
     */
    private Integer convertToInteger(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Integer) {
            return (Integer) value;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        if (value instanceof String) {
            try {
                return Integer.parseInt((String) value);
            } catch (NumberFormatException e) {
                log.warn("Failed to parse string to integer: {}", value);
                return null;
            }
        }
        log.warn("Unexpected type for integer conversion: {}", value.getClass());
        return null;
    }

    /**
     * Safely converts an Object to Number (Double).
     * Handles Integer, Double, and String types from JSON parsing.
     */
    private Double convertToDouble(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Double) {
            return (Double) value;
        }
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof String) {
            try {
                return Double.parseDouble((String) value);
            } catch (NumberFormatException e) {
                log.warn("Failed to parse string to double: {}", value);
                return null;
            }
        }
        log.warn("Unexpected type for double conversion: {}", value.getClass());
        return null;
    }

    private String buildDrawtextFilter(TextLayer textLayer, Integer width, Integer height, String inputLabel,
            String outputLabel) {
        Map<String, Object> details = textLayer.getDetails();

        // 텍스트 내용 (특수 문자 이스케이프)
        String text = escapeText((String) details.get("text"));

        // 폰트 설정
        // TODO: 폰트 파일 다운로드 및 로컬 경로 설정 필요
        // fontUrl이 있으면 다운로드하여 로컬 경로로 설정
        // 현재는 시스템 기본 폰트 사용
        @SuppressWarnings("unused")
        String fontFile = null; // 향후 폰트 파일 다운로드 기능 추가 시 사용

        // 폰트 크기
        Double fontSizeNum = convertToDouble(details.get("fontSize"));
        int fontSize = fontSizeNum != null ? fontSizeNum.intValue() : 24;

        // 색상 (hex to RGB)
        String color = (String) details.get("color");
        String fontColor = convertHexToFFmpegColor(color != null ? color : "#000000");

        // 위치
        // 프론트엔드에서 left, top은 composition 크기 기준 절대 좌표 (픽셀 단위)
        // FFmpeg drawtext의 x, y도 비디오 프레임 기준 절대 좌표이므로 그대로 사용
        Double leftNum = convertToDouble(details.get("left"));
        Double topNum = convertToDouble(details.get("top"));
        int x = leftNum != null ? leftNum.intValue() : 0;
        int y = topNum != null ? topNum.intValue() : 0;

        // 텍스트 박스 너비 (있으면 사용)
        Double textWidthNum = convertToDouble(details.get("width"));
        Integer textWidth = textWidthNum != null ? textWidthNum.intValue() : null;

        // 정렬
        // FFmpeg drawtext는 textAlign을 지원하지 않으므로 x 좌표를 수동으로 계산
        String textAlign = (String) details.get("textAlign");

        log.info("=== Text Layer Debug ===");
        log.info("Text: '{}'", text);
        log.info("Full details: {}", details);
        log.info("Text position: left={}, top={}, textAlign={}, compositionSize={}x{}, textWidth={}, fontSize={}",
                x, y, textAlign, width, height, textWidth, fontSize);
        String xExpr;
        if ("center".equals(textAlign)) {
            // center: left 위치가 텍스트 박스의 왼쪽 끝이므로,
            // 텍스트 박스 중심점을 계산하여 화면 중앙에 맞춤
            if (textWidth != null && textWidth > 0) {
                // 텍스트 박스 중심점 = left + width/2
                // 화면 중앙에 맞추려면: (w - text_w) / 2
                // 하지만 left 위치를 기준으로 하려면: left + (textWidth - text_w) / 2
                // 더 간단하게: left 위치를 중심점으로 변환
                xExpr = String.format("%d+(%d-text_w)/2", x, textWidth);
            } else {
                // 텍스트 박스 너비가 없으면 left 위치를 중심점으로 가정
                xExpr = String.format("%d-text_w/2", x);
            }
        } else if ("right".equals(textAlign)) {
            // right: left 위치가 텍스트 박스의 왼쪽 끝이므로,
            // 텍스트 박스 오른쪽 끝을 계산
            if (textWidth != null && textWidth > 0) {
                // 텍스트 박스 오른쪽 끝 = left + width
                // 텍스트의 오른쪽 끝을 맞추려면: left + width - text_w
                xExpr = String.format("%d+%d-text_w", x, textWidth);
            } else {
                // 텍스트 박스 너비가 없으면 left 위치를 오른쪽 끝으로 가정
                xExpr = String.format("%d-text_w", x);
            }
        } else {
            // left: left 위치가 텍스트 박스의 왼쪽 끝이므로 그대로 사용
            xExpr = String.valueOf(x);
        }

        // 텍스트 박스 크기 (선택적)
        // drawtext는 자동으로 줄바꿈하지 않으므로, 여러 줄 텍스트는 \n으로 구분되어야 함
        // width가 지정되어 있으면 텍스트 박스 크기로 사용 가능하지만,
        // 현재는 위치와 정렬만 처리

        // 시간 범위
        double startTime = textLayer.getStartTime();
        double duration = textLayer.getDuration();
        double endTime = startTime + duration;

        // drawtext 필터 구성
        StringBuilder filter = new StringBuilder();
        filter.append(String.format("[%s]drawtext=", inputLabel));

        // 폰트 파일이 있으면 추가 (향후 폰트 다운로드 기능 추가 시 활성화)
        // if (fontFile != null) {
        // filter.append(String.format("fontfile='%s':", fontFile));
        // }

        filter.append(String.format("text='%s':", text));
        filter.append(String.format("fontsize=%d:", fontSize));
        filter.append(String.format("fontcolor=%s:", fontColor));
        filter.append(String.format("x=%s:", xExpr));
        // y 좌표: FFmpeg drawtext의 y는 텍스트 baseline을 의미합니다.
        // 프론트엔드의 top은 텍스트 박스의 상단을 의미하므로,
        // baseline 위치를 맞추기 위해 fontSize를 더해줍니다.
        // (baseline은 대략 텍스트 상단에서 fontSize만큼 아래에 위치)
        int yBaseline = y + fontSize;
        filter.append(String.format("y=%d:", yBaseline));
        // enable은 마지막 파라미터이므로 콜론 없이 추가
        filter.append(String.format("enable='between(t,%f,%f)'[%s]", startTime, endTime, outputLabel));

        log.info("Generated drawtext filter: {}", filter.toString());
        log.info("=======================");
        return filter.toString();
    }

    private String escapeText(String text) {
        if (text == null) {
            return "";
        }
        // FFmpeg drawtext에서 특수 문자 이스케이프
        return text.replace("\\", "\\\\")
                .replace("'", "\\'")
                .replace(":", "\\:")
                .replace("[", "\\[")
                .replace("]", "\\]");
    }

    private String convertHexToFFmpegColor(String hex) {
        if (hex == null || hex.isEmpty()) {
            return "0x000000@1.0";
        }

        // # 제거
        hex = hex.replace("#", "");

        // RGB 추출
        int r, g, b;
        if (hex.length() == 6) {
            r = Integer.parseInt(hex.substring(0, 2), 16);
            g = Integer.parseInt(hex.substring(2, 4), 16);
            b = Integer.parseInt(hex.substring(4, 6), 16);
        } else if (hex.length() == 3) {
            r = Integer.parseInt(hex.substring(0, 1) + hex.substring(0, 1), 16);
            g = Integer.parseInt(hex.substring(1, 2) + hex.substring(1, 2), 16);
            b = Integer.parseInt(hex.substring(2, 3) + hex.substring(2, 3), 16);
        } else {
            return "0x000000@1.0";
        }

        return String.format("0x%02x%02x%02x@1.0", r, g, b);
    }

    // 내부 클래스
    private static class VideoLayer {
        private String src;
        private Double startTime;
        private Double duration;
        private String type;
        private Map<String, Object> details;

        public String getSrc() {
            return src;
        }

        public void setSrc(String src) {
            this.src = src;
        }

        public Double getStartTime() {
            return startTime;
        }

        public void setStartTime(Double startTime) {
            this.startTime = startTime;
        }

        public Double getDuration() {
            return duration;
        }

        public void setDuration(Double duration) {
            this.duration = duration;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public Map<String, Object> getDetails() {
            return details;
        }

        public void setDetails(Map<String, Object> details) {
            this.details = details;
        }
    }

    private static class AudioLayer {
        private String src;
        private Double startTime;
        private Double duration;
        private Double volume;
        private Double playbackRate;

        public String getSrc() {
            return src;
        }

        public void setSrc(String src) {
            this.src = src;
        }

        public Double getStartTime() {
            return startTime;
        }

        public void setStartTime(Double startTime) {
            this.startTime = startTime;
        }

        public Double getDuration() {
            return duration;
        }

        public void setDuration(Double duration) {
            this.duration = duration;
        }

        public Double getVolume() {
            return volume;
        }

        public void setVolume(Double volume) {
            this.volume = volume;
        }

        public Double getPlaybackRate() {
            return playbackRate;
        }

        public void setPlaybackRate(Double playbackRate) {
            this.playbackRate = playbackRate;
        }
    }

    private static class TextLayer {
        private String text;
        private Double startTime;
        private Double duration;
        private Map<String, Object> details;

        public String getText() {
            return text;
        }

        public void setText(String text) {
            this.text = text;
        }

        public Double getStartTime() {
            return startTime;
        }

        public void setStartTime(Double startTime) {
            this.startTime = startTime;
        }

        public Double getDuration() {
            return duration;
        }

        public void setDuration(Double duration) {
            this.duration = duration;
        }

        public Map<String, Object> getDetails() {
            return details;
        }

        public void setDetails(Map<String, Object> details) {
            this.details = details;
        }
    }
}
