# 웹사이트 클론 스크립트

이 폴더에는 bbanana.ai 웹사이트를 클론하는 유틸리티 스크립트들이 있습니다.

## 📁 파일 위치

**현재 위치**: `scripts/clone/`

모든 스크립트는 프로젝트 루트 기준으로 경로를 계산합니다:
- 스크립트 위치: `scripts/clone/clone_website_advanced.py`
- 프로젝트 루트: `scripts/clone` → `scripts` → 프로젝트 루트
- 출력 디렉토리: 프로젝트 루트의 `@clone/` 폴더

## 📋 파일 목록

- `clone_website.py` - 기본 클론 스크립트 (Playwright 사용)
- `clone_website_advanced.py` - 고급 클론 스크립트 (브라우저 렌더링)
- `clone_with_browser.py` - 브라우저 기반 클론 스크립트

## 🚀 사용 방법

### 기본 사용

```bash
# 프로젝트 루트에서
cd scripts/clone
python3 clone_website_advanced.py
```

또는

```bash
# 프로젝트 루트에서 직접 실행
python3 scripts/clone/clone_website_advanced.py
```

### 출력 위치

클론된 파일은 **프로젝트 루트의 `@clone/` 폴더**에 저장됩니다.

**경로 계산 로직:**
```python
script_dir = Path(__file__).parent      # scripts/clone/
project_root = script_dir.parent.parent # 프로젝트 루트
output_dir = project_root / '@clone'    # 프로젝트 루트/@clone
```

**경로 설명:**
- `Path(__file__)` = `scripts/clone/clone_website_advanced.py`
- `.parent` = `scripts/clone/`
- `.parent` = `scripts/`
- `.parent` = 프로젝트 루트

## ⚠️ 주의사항

- 이 스크립트들은 **참고용**으로만 사용됩니다
- 실제 개발에는 사용되지 않습니다
- 클론된 파일은 `@clone/` 폴더에 저장되며 참고용입니다
- 스크립트는 어디서 실행하든 프로젝트 루트 기준으로 경로를 계산합니다
