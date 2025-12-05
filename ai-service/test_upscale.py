"""
이미지 업스케일 테스트 스크립트
"""

import requests
import base64
from PIL import Image
import io

# 테스트용 이미지 URL 또는 로컬 파일 경로
TEST_IMAGE_URL = "https://picsum.photos/512/512"  # 랜덤 테스트 이미지

def test_upscale_from_url():
    """URL에서 이미지를 가져와 업스케일 테스트"""
    print("=" * 60)
    print("테스트 1: URL 이미지 업스케일 (PIL 방법)")
    print("=" * 60)
    
    response = requests.post(
        "http://localhost:8001/upscale",
        json={
            "image": TEST_IMAGE_URL,
            "scale": 2,
            "method": "pil"
        }
    )
    
    if response.status_code == 200:
        result = response.json()
        print(f"✅ 성공!")
        print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
        print(f"업스케일 크기: {result['upscaled_size']['width']}x{result['upscaled_size']['height']}")
        print(f"사용 방법: {result['method']}")
        print(f"배율: {result['scale']}")
        
        # 업스케일된 이미지 저장
        upscaled_data = result['upscaled_image'].split(',')[1]
        upscaled_bytes = base64.b64decode(upscaled_data)
        with open("upscaled_test.png", "wb") as f:
            f.write(upscaled_bytes)
        print(f"업스케일된 이미지 저장: upscaled_test.png")
    else:
        print(f"❌ 실패: {response.status_code}")
        print(response.text)

def test_upscale_from_base64():
    """Base64 이미지를 업스케일 테스트"""
    print("\n" + "=" * 60)
    print("테스트 2: Base64 이미지 업스케일 (PIL 방법)")
    print("=" * 60)
    
    # 작은 테스트 이미지 생성
    img = Image.new('RGB', (256, 256), color='red')
    buffer = io.BytesIO()
    img.save(buffer, format='JPEG')
    img_bytes = buffer.getvalue()
    img_base64 = base64.b64encode(img_bytes).decode('utf-8')
    img_data_url = f"data:image/jpeg;base64,{img_base64}"
    
    response = requests.post(
        "http://localhost:8001/upscale",
        json={
            "image": img_data_url,
            "scale": 2,
            "method": "pil"
        }
    )
    
    if response.status_code == 200:
        result = response.json()
        print(f"✅ 성공!")
        print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
        print(f"업스케일 크기: {result['upscaled_size']['width']}x{result['upscaled_size']['height']}")
    else:
        print(f"❌ 실패: {response.status_code}")
        print(response.text)

def test_upscale_opencv():
    """OpenCV 방법 테스트 (설치된 경우)"""
    print("\n" + "=" * 60)
    print("테스트 3: OpenCV 방법 테스트")
    print("=" * 60)
    
    try:
        import cv2
        print("OpenCV 설치됨")
    except ImportError:
        print("⚠️  OpenCV가 설치되지 않았습니다. 이 테스트는 건너뜁니다.")
        return
    
    response = requests.post(
        "http://localhost:8001/upscale",
        json={
            "image": TEST_IMAGE_URL,
            "scale": 2,
            "method": "opencv"
        }
    )
    
    if response.status_code == 200:
        result = response.json()
        print(f"✅ 성공!")
        print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
        print(f"업스케일 크기: {result['upscaled_size']['width']}x{result['upscaled_size']['height']}")
    else:
        print(f"❌ 실패: {response.status_code}")
        print(response.text)

def test_upscale_realesrgan():
    """Real-ESRGAN 방법 테스트 (설치된 경우)"""
    print("\n" + "=" * 60)
    print("테스트 4: Real-ESRGAN 방법 테스트 (고품질)")
    print("=" * 60)
    
    try:
        from realesrgan import RealESRGANer
        print("Real-ESRGAN 설치됨")
    except ImportError:
        print("⚠️  Real-ESRGAN이 설치되지 않았습니다. 이 테스트는 건너뜁니다.")
        print("설치 방법: pip install realesrgan basicsr")
        return
    
    response = requests.post(
        "http://localhost:8001/upscale",
        json={
            "image": TEST_IMAGE_URL,
            "method": "realesrgan"  # Real-ESRGAN은 항상 4배
        },
        timeout=120  # Real-ESRGAN은 시간이 오래 걸릴 수 있음
    )
    
    if response.status_code == 200:
        result = response.json()
        print(f"✅ 성공!")
        print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
        print(f"업스케일 크기: {result['upscaled_size']['width']}x{result['upscaled_size']['height']}")
        print(f"사용 방법: {result['method']}")
    else:
        print(f"❌ 실패: {response.status_code}")
        print(response.text)

if __name__ == "__main__":
    print("이미지 업스케일 API 테스트")
    print("서버가 http://localhost:8001 에서 실행 중이어야 합니다.\n")
    
    try:
        # 기본 테스트
        test_upscale_from_url()
        test_upscale_from_base64()
        
        # 선택적 테스트
        test_upscale_opencv()
        test_upscale_realesrgan()
        
        print("\n" + "=" * 60)
        print("모든 테스트 완료!")
        print("=" * 60)
    except requests.exceptions.ConnectionError:
        print("❌ 서버에 연결할 수 없습니다.")
        print("AI 서비스가 http://localhost:8001 에서 실행 중인지 확인하세요.")
    except Exception as e:
        print(f"❌ 오류 발생: {e}")

