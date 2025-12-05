"""
이미지 배경 제거 테스트 스크립트
"""

import requests
import base64
from PIL import Image
import io

# 테스트용 이미지 URL 또는 로컬 파일 경로
TEST_IMAGE_URL = "https://picsum.photos/512/512"  # 랜덤 테스트 이미지

def test_remove_background_from_url():
    """URL에서 이미지를 가져와 배경 제거 테스트"""
    print("=" * 60)
    print("테스트 1: URL 이미지 배경 제거 (rembg 방법)")
    print("=" * 60)
    
    try:
        response = requests.post(
            "http://localhost:8001/remove-background",
            json={
                "image": TEST_IMAGE_URL,
                "method": "rembg",
                "model": "u2net"
            },
            timeout=60  # rembg는 시간이 걸릴 수 있음
        )
        
        if response.status_code == 200:
            result = response.json()
            print(f"✅ 성공!")
            print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
            print(f"결과 크기: {result['result_size']['width']}x{result['result_size']['height']}")
            print(f"사용 방법: {result['method']}")
            if result.get('model'):
                print(f"모델: {result['model']}")
            
            # 배경 제거된 이미지 저장
            result_data = result['result_image'].split(',')[1]
            result_bytes = base64.b64decode(result_data)
            with open("background_removed_test.png", "wb") as f:
                f.write(result_bytes)
            print(f"배경 제거된 이미지 저장: background_removed_test.png")
        else:
            print(f"❌ 실패: {response.status_code}")
            print(response.text)
    except requests.exceptions.Timeout:
        print("⚠️  타임아웃: rembg가 설치되지 않았거나 모델 다운로드 중일 수 있습니다.")
        print("rembg 설치: pip install rembg")
    except Exception as e:
        print(f"❌ 오류: {e}")

def test_remove_background_from_base64():
    """Base64 이미지를 배경 제거 테스트"""
    print("\n" + "=" * 60)
    print("테스트 2: Base64 이미지 배경 제거 (rembg 방법)")
    print("=" * 60)
    
    # 작은 테스트 이미지 생성
    img = Image.new('RGB', (256, 256), color='red')
    buffer = io.BytesIO()
    img.save(buffer, format='JPEG')
    img_bytes = buffer.getvalue()
    img_base64 = base64.b64encode(img_bytes).decode('utf-8')
    img_data_url = f"data:image/jpeg;base64,{img_base64}"
    
    try:
        response = requests.post(
            "http://localhost:8001/remove-background",
            json={
                "image": img_data_url,
                "method": "rembg",
                "model": "u2net"
            },
            timeout=60
        )
        
        if response.status_code == 200:
            result = response.json()
            print(f"✅ 성공!")
            print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
            print(f"결과 크기: {result['result_size']['width']}x{result['result_size']['height']}")
        else:
            print(f"❌ 실패: {response.status_code}")
            print(response.text)
    except requests.exceptions.Timeout:
        print("⚠️  타임아웃: rembg가 설치되지 않았거나 모델 다운로드 중일 수 있습니다.")
    except Exception as e:
        print(f"❌ 오류: {e}")

def test_remove_background_pil():
    """PIL 방법 테스트 (크로마키 제거)"""
    print("\n" + "=" * 60)
    print("테스트 3: PIL 방법 테스트 (크로마키 제거)")
    print("=" * 60)
    
    # 녹색 배경 이미지 생성 (크로마키)
    img = Image.new('RGB', (256, 256), color=(0, 255, 0))  # 녹색 배경
    # 중앙에 빨간 원 그리기
    from PIL import ImageDraw
    draw = ImageDraw.Draw(img)
    draw.ellipse([64, 64, 192, 192], fill='red')
    
    buffer = io.BytesIO()
    img.save(buffer, format='JPEG')
    img_bytes = buffer.getvalue()
    img_base64 = base64.b64encode(img_bytes).decode('utf-8')
    img_data_url = f"data:image/jpeg;base64,{img_base64}"
    
    response = requests.post(
        "http://localhost:8001/remove-background",
        json={
            "image": img_data_url,
            "method": "pil"
        }
    )
    
    if response.status_code == 200:
        result = response.json()
        print(f"✅ 성공!")
        print(f"원본 크기: {result['original_size']['width']}x{result['original_size']['height']}")
        print(f"결과 크기: {result['result_size']['width']}x{result['result_size']['height']}")
        
        # 결과 이미지 저장
        result_data = result['result_image'].split(',')[1]
        result_bytes = base64.b64decode(result_data)
        with open("background_removed_pil_test.png", "wb") as f:
            f.write(result_bytes)
        print(f"배경 제거된 이미지 저장: background_removed_pil_test.png")
    else:
        print(f"❌ 실패: {response.status_code}")
        print(response.text)

def test_rembg_models():
    """다양한 rembg 모델 테스트"""
    print("\n" + "=" * 60)
    print("테스트 4: 다양한 rembg 모델 테스트")
    print("=" * 60)
    
    models = ["u2net", "u2net_human_seg", "silueta", "isnet-general-use"]
    
    for model in models:
        print(f"\n모델: {model}")
        try:
            response = requests.post(
                "http://localhost:8001/remove-background",
                json={
                    "image": TEST_IMAGE_URL,
                    "method": "rembg",
                    "model": model
                },
                timeout=60
            )
            
            if response.status_code == 200:
                result = response.json()
                print(f"  ✅ 성공 - 크기: {result['result_size']['width']}x{result['result_size']['height']}")
            else:
                print(f"  ❌ 실패: {response.status_code}")
        except Exception as e:
            print(f"  ❌ 오류: {e}")

if __name__ == "__main__":
    print("이미지 배경 제거 API 테스트")
    print("서버가 http://localhost:8001 에서 실행 중이어야 합니다.\n")
    
    try:
        # 기본 테스트
        test_remove_background_from_url()
        test_remove_background_from_base64()
        test_remove_background_pil()
        
        # 선택적 테스트 (rembg 설치된 경우)
        try:
            from rembg import remove
            test_rembg_models()
        except ImportError:
            print("\n⚠️  rembg가 설치되지 않았습니다.")
            print("고품질 배경 제거를 위해 설치: pip install rembg")
        
        print("\n" + "=" * 60)
        print("모든 테스트 완료!")
        print("=" * 60)
    except requests.exceptions.ConnectionError:
        print("❌ 서버에 연결할 수 없습니다.")
        print("AI 서비스가 http://localhost:8001 에서 실행 중인지 확인하세요.")
    except Exception as e:
        print(f"❌ 오류 발생: {e}")

