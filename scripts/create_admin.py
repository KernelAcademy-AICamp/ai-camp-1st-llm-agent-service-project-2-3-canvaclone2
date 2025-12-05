#!/usr/bin/env python3
"""
초기 관리자 계정 생성 스크립트

사용법:
    python3 create_admin.py

이 스크립트는 MariaDB에 직접 접속하여 관리자 계정을 생성합니다.
bcrypt를 사용하여 비밀번호를 해시화합니다.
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
    'database': 'bbanana',
    'charset': 'utf8mb4',
}

def hash_password(password):
    """bcrypt를 사용하여 비밀번호 해시화"""
    # Spring Security의 BCryptPasswordEncoder와 호환되는 방식
    salt = bcrypt.gensalt(rounds=10)
    hashed = bcrypt.hashpw(password.encode('utf-8'), salt)
    return hashed.decode('utf-8')

def create_admin_user():
    """관리자 계정 생성"""
    print("=" * 60)
    print("관리자 계정 생성 스크립트")
    print("=" * 60)
    print()

    # 관리자 정보 입력
    email = input("관리자 이메일 (기본: admin@bbanana.com): ").strip() or "admin@bbanana.com"
    password = input("관리자 비밀번호 (기본: admin123): ").strip() or "admin123"
    name = input("관리자 이름 (기본: Admin): ").strip() or "Admin"

    print()
    print(f"이메일: {email}")
    print(f"이름: {name}")
    print()

    confirm = input("관리자 계정을 생성하시겠습니까? (y/N): ").strip().lower()
    if confirm != 'y':
        print("취소되었습니다.")
        return

    try:
        # 데이터베이스 연결
        connection = pymysql.connect(**DB_CONFIG)
        cursor = connection.cursor()

        # 기존 계정 확인
        cursor.execute("SELECT id, role FROM users WHERE email = %s", (email,))
        existing_user = cursor.fetchone()

        if existing_user:
            user_id, current_role = existing_user
            if current_role == 'ADMIN':
                print(f"✗ 이미 관리자 계정이 존재합니다. (ID: {user_id})")
                connection.close()
                return
            else:
                # 기존 사용자를 관리자로 변경
                cursor.execute("UPDATE users SET role = 'ADMIN' WHERE email = %s", (email,))
                connection.commit()
                print(f"✓ 기존 사용자를 관리자로 변경했습니다. (ID: {user_id})")
                connection.close()
                return

        # 비밀번호 해시화
        hashed_password = hash_password(password)
        now = datetime.now().strftime('%Y-%m-%d %H:%M:%S')

        # 관리자 계정 생성
        sql = """
        INSERT INTO users (email, password, name, credits, role, created_at, updated_at)
        VALUES (%s, %s, %s, %s, %s, %s, %s)
        """
        cursor.execute(sql, (email, hashed_password, name, 1000, 'ADMIN', now, now))
        connection.commit()

        user_id = cursor.lastrowid

        print()
        print("=" * 60)
        print(f"✓ 관리자 계정이 생성되었습니다.")
        print("=" * 60)
        print(f"ID: {user_id}")
        print(f"이메일: {email}")
        print(f"이름: {name}")
        print(f"크레딧: 1000")
        print(f"역할: ADMIN")
        print()
        print("이제 이 계정으로 로그인하여 /admin 페이지에 접근할 수 있습니다.")
        print()

        connection.close()

    except pymysql.Error as e:
        print(f"✗ 데이터베이스 오류: {e}")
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

    create_admin_user()
