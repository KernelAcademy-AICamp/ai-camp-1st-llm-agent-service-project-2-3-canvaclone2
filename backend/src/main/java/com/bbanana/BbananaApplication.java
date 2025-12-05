// Nano Banana 프로젝트의 메인 Spring Boot 애플리케이션 클래스
// docs/ARCHITECTURE.md의 "Spring Boot Backend" 컴포넌트 시작점
// - 포트: 8080
// - 역할: 메인 API 서버, 비즈니스 로직 처리, Kafka Producer/Consumer 관리

package com.bbanana;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;

/**
 * Nano Banana 메인 애플리케이션 클래스
 *
 * docs/ARCHITECTURE.md의 전체 아키텍처에서 Spring Boot Backend의 진입점
 *
 * @SpringBootApplication: 자동 구성, 컴포넌트 스캔, 설정 클래스 활성화
 * - 자동 구성: 데이터베이스, Kafka, 보안 등 자동 설정
 * - 컴포넌트 스캔: @Controller, @Service, @Repository 등 자동 등록
 * - 설정 클래스: @Configuration 클래스들 자동 로드
 *
 * 실행 순서 (docs/ARCHITECTURE.md 참고):
 * 1. Docker 컨테이너 시작 (MariaDB, Kafka)
 * 2. FastAPI AI 서비스 시작 (포트 8001)
 * 3. Spring Boot 백엔드 시작 (포트 8080) ← 여기
 * 4. Frontend 시작
 */
@SpringBootApplication
public class BbananaApplication {

    /**
     * 애플리케이션 메인 메소드
     *
     * Spring Boot 애플리케이션의 시작점으로 JVM이 가장 먼저 호출하는 메소드
     * 내부적으로 SpringApplication.run()을 통해 애플리케이션 컨텍스트 초기화
     *
     * @param args 커맨드 라인 인자 (프로필 설정 등에 사용)
     */
    public static void main(String[] args) {
        SpringApplication.run(BbananaApplication.class, args);
    }
}

