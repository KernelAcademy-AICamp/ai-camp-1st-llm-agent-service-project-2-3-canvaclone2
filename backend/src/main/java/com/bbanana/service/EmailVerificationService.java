package com.bbanana.service;

import com.bbanana.config.EmailVerificationConfig;
import com.bbanana.entity.User;
import com.bbanana.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 이메일 인증 서비스
 * Gmail SMTP를 사용하여 이메일 인증을 처리합니다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EmailVerificationService {
    
    private final JavaMailSender mailSender;
    private final UserRepository userRepository;
    private final EmailVerificationConfig emailVerificationConfig;
    
    @Value("${frontend.url}")
    private String frontendUrl;
    
    @Value("${spring.mail.username}")
    private String fromEmail;
    
    /**
     * 이메일 인증 토큰 생성 및 발송
     * 
     * email.verification.required 설정에 따라 동작:
     * - true: 이메일 인증이 필수 (이메일 발송)
     * - false: 이메일 인증 스킵 (로그만 출력)
     */
    @Transactional
    public void sendVerificationEmail(User user) {
        // 이메일 인증이 필수가 아닌 경우 (테스트 모드)
        if (!emailVerificationConfig.isEmailVerificationRequired()) {
            log.info("이메일 인증이 비활성화되었습니다. 스킵합니다: {}", user.getEmail());
            return;
        }
        
        // 인증 토큰 생성
        String token = UUID.randomUUID().toString();
        
        // 토큰 저장 (24시간 유효)
        user.setEmailVerificationToken(token);
        user.setEmailVerificationTokenExpiresAt(LocalDateTime.now().plusHours(24));
        userRepository.save(user);
        
        // 인증 링크 생성
        String verificationLink = frontendUrl + "/verify-email?token=" + token;
        
        // 이메일 전송
        try {
            sendEmail(
                user.getEmail(),
                "BBANANA 이메일 인증",
                buildVerificationEmailContent(user.getName(), verificationLink)
            );
            log.info("인증 이메일 발송 성공: {}", user.getEmail());
        } catch (MessagingException e) {
            log.error("인증 이메일 발송 실패: {}", user.getEmail(), e);
            throw new RuntimeException("이메일 발송에 실패했습니다: " + e.getMessage());
        }
    }
    
    /**
     * 이메일 인증 처리
     */
    @Transactional
    public User verifyEmail(String token) {
        User user = userRepository.findByEmailVerificationToken(token)
                .orElseThrow(() -> new RuntimeException("유효하지 않은 인증 토큰입니다."));
        
        // 토큰 만료 확인
        if (user.getEmailVerificationTokenExpiresAt().isBefore(LocalDateTime.now())) {
            throw new RuntimeException("인증 토큰이 만료되었습니다. 새로운 인증 이메일을 요청해주세요.");
        }
        
        // 이메일 인증 완료
        user.setEmailVerified(true);
        user.setEmailVerificationToken(null);
        user.setEmailVerificationTokenExpiresAt(null);
        
        userRepository.save(user);
        log.info("이메일 인증 완료: {}", user.getEmail());
        
        return user;
    }
    
    /**
     * 이메일 전송 (HTML)
     */
    private void sendEmail(String to, String subject, String htmlContent) throws MessagingException {
        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
        
        helper.setFrom(fromEmail);
        helper.setTo(to);
        helper.setSubject(subject);
        helper.setText(htmlContent, true); // HTML 형식
        
        mailSender.send(message);
    }
    
    /**
     * 인증 이메일 HTML 내용 생성
     */
    private String buildVerificationEmailContent(String userName, String verificationLink) {
        return """
            <!DOCTYPE html>
            <html>
            <head>
                <meta charset="UTF-8">
                <style>
                    body {
                        font-family: 'Apple SD Gothic Neo', 'Malgun Gothic', sans-serif;
                        line-height: 1.6;
                        color: #333;
                    }
                    .container {
                        max-width: 600px;
                        margin: 0 auto;
                        padding: 20px;
                        background-color: #f9f9f9;
                    }
                    .content {
                        background-color: white;
                        padding: 30px;
                        border-radius: 10px;
                        box-shadow: 0 2px 4px rgba(0,0,0,0.1);
                    }
                    .header {
                        text-align: center;
                        margin-bottom: 30px;
                    }
                    .logo {
                        font-size: 32px;
                        font-weight: bold;
                        color: #4CAF50;
                    }
                    .button {
                        display: inline-block;
                        padding: 12px 30px;
                        background-color: #4CAF50;
                        color: white !important;
                        text-decoration: none;
                        border-radius: 5px;
                        margin: 20px 0;
                        font-weight: bold;
                    }
                    .footer {
                        text-align: center;
                        margin-top: 30px;
                        color: #666;
                        font-size: 12px;
                    }
                </style>
            </head>
            <body>
                <div class="container">
                    <div class="content">
                        <div class="header">
                            <div class="logo">🍌 BBANANA</div>
                        </div>
                        <h2>안녕하세요, %s님!</h2>
                        <p>BBANANA에 가입해 주셔서 감사합니다.</p>
                        <p>아래 버튼을 클릭하여 이메일 인증을 완료해주세요.</p>
                        <p style="text-align: center;">
                            <a href="%s" class="button">이메일 인증하기</a>
                        </p>
                        <p style="color: #666; font-size: 14px;">
                            버튼이 작동하지 않으면 아래 링크를 복사하여 브라우저에 붙여넣으세요:<br>
                            <a href="%s" style="color: #4CAF50;">%s</a>
                        </p>
                        <p style="color: #666; font-size: 14px; margin-top: 30px;">
                            ※ 이 링크는 24시간 동안 유효합니다.<br>
                            ※ 본인이 요청하지 않은 경우 이 메일을 무시하세요.
                        </p>
                    </div>
                    <div class="footer">
                        <p>© 2025 BBANANA.AI All rights reserved</p>
                    </div>
                </div>
            </body>
            </html>
            """.formatted(userName, verificationLink, verificationLink, verificationLink);
    }
}

