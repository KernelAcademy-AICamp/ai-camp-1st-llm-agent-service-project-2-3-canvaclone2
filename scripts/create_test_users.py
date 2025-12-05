#!/usr/bin/env python3
"""
테스트 사용자 생성 스크립트

사용법:
    python3 create_test_users.py

이 스크립트는 MariaDB에 직접 접속하여 테스트 사용자 2명을 생성합니다.
- 일반 유저: test@test.com / password123
- 관리자: admin@admin.com / password123
"""

import pymysql
import bcrypt
import sys
from datetime import datetime

# 데이터베이스 설정
DB_CONFIG = {
    'host': 'localhost',
    'port': 3306,
    'user': 'root',
    'password': 'root',
    'database': 'bbanana_dev',
    'charset': 'utf8mb4',
}

def hash_password(password):
    """bcrypt를 사용하여 비밀번호 해시화"""
    # Spring Security의 BCryptPasswordEncoder와 호환되는 방식
    salt = bcrypt.gensalt(rounds=10)
    hashed = bcrypt.hashpw(password.encode('utf-8'), salt)
    return hashed.decode('utf-8')

def create_user(email, password, name, role, credits=100):
    """사용자 계정 생성"""
    try:
        # 데이터베이스 연결
        connection = pymysql.connect(**DB_CONFIG)
        cursor = connection.cursor()

        # 기존 계정 확인
        cursor.execute("SELECT id, role FROM users WHERE email = %s", (email,))
        existing_user = cursor.fetchone()

        if existing_user:
            user_id, current_role = existing_user
            # 기존 사용자 정보 업데이트
            hashed_password = hash_password(password)
            now = datetime.now().strftime('%Y-%m-%d %H:%M:%S')
            cursor.execute(
                "UPDATE users SET password = %s, name = %s, role = %s, credits = %s, updated_at = %s WHERE email = %s",
                (hashed_password, name, role, credits, now, email)
            )
            connection.commit()
            print(f"✓ 기존 사용자 업데이트: {email} (ID: {user_id}, 역할: {role})")
            connection.close()
            return user_id

        # 비밀번호 해시화
        hashed_password = hash_password(password)
        now = datetime.now().strftime('%Y-%m-%d %H:%M:%S')

        # 사용자 계정 생성
        sql = """
        INSERT INTO users (email, password, name, credits, role, email_verified, auth_provider, created_at, updated_at)
        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
        """
        cursor.execute(sql, (email, hashed_password, name, credits, role, True, 'LOCAL', now, now))
        connection.commit()

        user_id = cursor.lastrowid
        print(f"✓ 사용자 생성 완료: {email} (ID: {user_id}, 역할: {role})")

        connection.close()
        return user_id

    except pymysql.Error as e:
        print(f"✗ 데이터베이스 오류 ({email}): {e}")
        return None
    except Exception as e:
        print(f"✗ 오류 발생 ({email}): {e}")
        return None

def main():
    """메인 함수"""
    print("=" * 60)
    print("테스트 사용자 생성 스크립트")
    print("=" * 60)
    print()

    # 사용자 목록
    users = [
        {
            'email': 'test@test.com',
            'password': 'password123',
            'name': '테스트 사용자',
            'role': 'USER',
            'credits': 100
        },
        {
            'email': 'admin@admin.com',
            'password': 'password123',
            'name': '관리자',
            'role': 'ADMIN',
            'credits': 1000
        }
    ]

    print("생성할 사용자 목록:")
    for user in users:
        print(f"  - {user['email']} ({user['role']})")
    print()

    try:
        # 데이터베이스 연결 테스트
        connection = pymysql.connect(**DB_CONFIG)
        connection.close()
        print("✓ 데이터베이스 연결 성공")
        print()

        # 사용자 생성
        for user in users:
            create_user(
                user['email'],
                user['password'],
                user['name'],
                user['role'],
                user['credits']
            )

        print()
        print("=" * 60)
        print("✓ 모든 사용자 생성 완료")
        print("=" * 60)
        print()
        print("생성된 계정:")
        print("  일반 유저: test@test.com / password123")
        print("  관리자: admin@admin.com / password123")
        print()

    except pymysql.Error as e:
        print(f"✗ 데이터베이스 연결 오류: {e}")
        print("MariaDB가 실행 중인지 확인하세요.")
        sys.exit(1)
    except Exception as e:
        print(f"✗ 오류 발생: {e}")
        sys.exit(1)

if __name__ == '__main__':
    try:
        import bcrypt
    except ImportError:
        print("✗ bcrypt 모듈이 설치되지 않았습니다.")
        print("다음 명령어로 설치하세요: pip install bcrypt pymysql")
        sys.exit(1)

    try:
        import pymysql
    except ImportError:
        print("✗ pymysql 모듈이 설치되지 않았습니다.")
        print("다음 명령어로 설치하세요: pip install pymysql bcrypt")
        sys.exit(1)

    main()
