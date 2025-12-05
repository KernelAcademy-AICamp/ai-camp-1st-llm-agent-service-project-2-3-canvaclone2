package com.bbanana.service.storage;

import java.util.Map;

/**
 * Storage Provider 인터페이스
 * AWS S3와 Cloudflare R2를 추상화
 */
public interface StorageProvider {
    
    /**
     * Presigned URL 생성 (업로드용)
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @param expirationMinutes 만료 시간 (분)
     * @return Presigned URL
     */
    String generatePresignedUploadUrl(String bucketName, String key, int expirationMinutes);
    
    /**
     * Presigned URL 생성 (다운로드용)
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @param expirationMinutes 만료 시간 (분)
     * @return Presigned URL
     */
    String generatePresignedDownloadUrl(String bucketName, String key, int expirationMinutes);
    
    /**
     * 멀티파트 업로드용 Presigned URL 생성
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @param uploadId 업로드 ID
     * @param partNumber 파트 번호
     * @param expirationMinutes 만료 시간 (분)
     * @return Presigned URL
     */
    String generatePresignedUrlForPart(String bucketName, String key, String uploadId, int partNumber, int expirationMinutes);
    
    /**
     * 멀티파트 업로드 시작
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @return 업로드 ID
     */
    String initiateMultipartUpload(String bucketName, String key);
    
    /**
     * 멀티파트 업로드 파트 업로드
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @param uploadId 업로드 ID
     * @param partNumber 파트 번호
     * @param inputStream 파트 데이터 스트림
     * @param partSize 파트 크기
     * @return ETag
     */
    String uploadPart(String bucketName, String key, String uploadId, int partNumber, java.io.InputStream inputStream, long partSize);
    
    /**
     * 멀티파트 업로드 완료
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @param uploadId 업로드 ID
     * @param partETags 파트별 ETag 맵
     * @return 파일 URL
     */
    String completeMultipartUpload(String bucketName, String key, String uploadId, Map<Integer, String> partETags);
    
    /**
     * 파일 다운로드 (스트리밍)
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @return 파일 스트림
     */
    java.io.InputStream downloadFile(String bucketName, String key);
    
    /**
     * 파일 업로드
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @param filePath 로컬 파일 경로
     * @param contentType 컨텐츠 타입
     * @return 파일 URL
     */
    String uploadFile(String bucketName, String key, java.nio.file.Path filePath, String contentType);
    
    /**
     * Provider 이름
     * 
     * @return "aws" or "cloudflare"
     */
    String getProviderName();
    
    /**
     * 파일의 직접 URL 생성 (만료되지 않는 Public URL)
     * **외부 반환용 - 클라이언트에게 제공할 URL (CloudFront/CDN 포함 가능)**
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키
     * @return 파일 URL (만료되지 않음, CloudFront/CDN URL 가능)
     */
    String getFileUrl(String bucketName, String key);
    
    /**
     * S3/R2 키를 기반으로 순수 Storage URL 생성
     * **내부 처리용 - DB 저장 시 사용, S3/R2 직접 접근이 필요할 때 사용**
     * 
     * @param bucketName 버킷 이름
     * @param key S3/R2 키 (경로)
     * @return Storage URL (S3 URL 또는 R2 URL, CloudFront/CDN URL 아님)
     */
    String getS3Url(String bucketName, String key);
}

