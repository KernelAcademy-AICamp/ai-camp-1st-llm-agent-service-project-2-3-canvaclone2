#!/usr/bin/env python3
"""
향상된 웹사이트 클론 스크립트 - 모든 에셋 다운로드
"""

import os
import re
import json
import time
import requests
from urllib.parse import urljoin, urlparse, unquote
from pathlib import Path
from bs4 import BeautifulSoup
from playwright.sync_api import sync_playwright

# 모든 페이지 URL 목록
PAGES_TO_CLONE = [
    'https://bbanana.ai/',
    'https://bbanana.ai/bbanana',
    'https://bbanana.ai/ai-board',
    'https://bbanana.ai/ai-services',
    'https://bbanana.ai/subscription-management',
    'https://bbanana.ai/creator-lounge',
    'https://bbanana.ai/credit-purchase',
    'https://bbanana.ai/about',
    'https://bbanana.ai/privacy-policy',
    'https://bbanana.ai/terms-of-service',
]

class WebsiteCloner:
    def __init__(self, base_url, output_dir):
        self.base_url = base_url.rstrip('/')
        self.domain = urlparse(base_url).netloc
        self.output_dir = Path(output_dir)
        self.downloaded_assets = set()
        self.all_assets = set()  # 모든 발견된 에셋
        self.session = requests.Session()
        self.session.headers.update({
            'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36'
        })
        
        # 출력 디렉토리 생성
        self.output_dir.mkdir(parents=True, exist_ok=True)
        (self.output_dir / 'assets').mkdir(exist_ok=True)
        (self.output_dir / 'fonts').mkdir(exist_ok=True)
        
    def is_same_domain(self, url):
        """같은 도메인인지 확인"""
        if not url:
            return False
        parsed = urlparse(url)
        return parsed.netloc == self.domain or parsed.netloc == '' or not parsed.netloc
    
    def normalize_url(self, url):
        """URL 정규화"""
        if not url:
            return None
        if url.startswith('//'):
            url = 'https:' + url
        elif url.startswith('/'):
            url = self.base_url + url
        elif not url.startswith('http'):
            url = urljoin(self.base_url, url)
        return url.rstrip('/')
    
    def get_file_path(self, url, is_asset=False):
        """URL을 파일 경로로 변환"""
        parsed = urlparse(url)
        path = unquote(parsed.path)
        
        if path == '/' or path == '':
            return self.output_dir / 'index.html'
        
        # 에셋 파일 처리
        if is_asset or '/assets/' in path or path.startswith('/assets'):
            filename = os.path.basename(path)
            if not filename:
                filename = 'index.html'
            # 파일명이 너무 길면 해시 사용
            if len(filename) > 200:
                import hashlib
                filename = hashlib.md5(filename.encode()).hexdigest() + os.path.splitext(filename)[1]
            return self.output_dir / 'assets' / filename
        
        # 폰트 파일 처리
        if 'fonts.gstatic.com' in url or 'fonts.googleapis.com' in url:
            filename = os.path.basename(path)
            if not filename:
                filename = 'font.css'
            # 쿼리 파라미터 제거
            if '?' in filename:
                filename = filename.split('?')[0]
            return self.output_dir / 'fonts' / filename
        
        # 일반 페이지 처리
        if path.endswith('/'):
            path = path.rstrip('/') + '/index.html'
        elif not os.path.splitext(path)[1]:
            path = path + '/index.html'
        
        # 경로에서 도메인 제거
        path = path.lstrip('/')
        file_path = self.output_dir / path
        
        # 디렉토리 생성
        file_path.parent.mkdir(parents=True, exist_ok=True)
        
        return file_path
    
    def download_file(self, url, file_path):
        """파일 다운로드"""
        if url in self.downloaded_assets:
            return True
        
        try:
            print(f"    다운로드: {os.path.basename(str(file_path))}")
            response = self.session.get(url, timeout=30, stream=True, allow_redirects=True)
            response.raise_for_status()
            
            # 파일 저장
            file_path.parent.mkdir(parents=True, exist_ok=True)
            with open(file_path, 'wb') as f:
                for chunk in response.iter_content(chunk_size=8192):
                    if chunk:
                        f.write(chunk)
            
            self.downloaded_assets.add(url)
            return True
        except Exception as e:
            print(f"    다운로드 실패: {e}")
            return False
    
    def extract_all_assets(self, html_content):
        """HTML에서 모든 에셋 추출"""
        soup = BeautifulSoup(html_content, 'html.parser')
        assets = set()
        
        # CSS 파일
        for link in soup.find_all('link', rel='stylesheet', href=True):
            href = link.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized:
                    assets.add(normalized)
        
        # JavaScript 파일
        for script in soup.find_all('script', src=True):
            src = script.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized:
                    assets.add(normalized)
        
        # 이미지
        for img in soup.find_all('img', src=True):
            src = img.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized:
                    assets.add(normalized)
        
        # favicon
        for link in soup.find_all('link', rel=['icon', 'shortcut icon', 'apple-touch-icon']):
            href = link.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized:
                    assets.add(normalized)
        
        # meta images (og:image, twitter:image 등)
        for meta in soup.find_all('meta', property=True):
            prop = meta.get('property', '')
            content = meta.get('content', '')
            if 'image' in prop.lower() and content:
                normalized = self.normalize_url(content)
                if normalized:
                    assets.add(normalized)
        
        # 비디오
        for video in soup.find_all(['video', 'source'], src=True):
            src = video.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized:
                    assets.add(normalized)
        
        # 인라인 스타일의 배경 이미지
        for tag in soup.find_all(style=True):
            style_content = tag.get('style', '')
            urls = re.findall(r'url\(["\']?([^"\']+)["\']?\)', style_content)
            for url in urls:
                normalized = self.normalize_url(url)
                if normalized:
                    assets.add(normalized)
        
        return list(assets)
    
    def collect_network_assets(self, page):
        """네트워크 요청에서 에셋 수집"""
        assets = set()
        try:
            # 모든 네트워크 요청 가져오기
            for request in page.context.request_log:
                url = request.url
                # 에셋 파일만 필터링
                if any(ext in url.lower() for ext in ['.css', '.js', '.png', '.jpg', '.jpeg', '.gif', '.svg', '.webp', '.ico', '.woff', '.woff2', '.ttf', '.eot', '.mp4', '.webm']):
                    normalized = self.normalize_url(url)
                    if normalized:
                        assets.add(normalized)
        except:
            pass
        return list(assets)
    
    def process_page_with_playwright(self, url, page):
        """Playwright를 사용하여 페이지 처리"""
        print(f"\n처리 중: {url}")
        
        try:
            # 페이지 로드
            page.goto(url, wait_until='networkidle', timeout=60000)
            time.sleep(3)  # 추가 렌더링 시간
            
            # HTML 가져오기
            html_content = page.content()
            
            # HTML에서 에셋 추출
            html_assets = self.extract_all_assets(html_content)
            
            # 네트워크 요청에서 에셋 수집
            network_assets = self.collect_network_assets(page)
            
            # 모든 에셋 합치기
            all_page_assets = set(html_assets + network_assets)
            self.all_assets.update(all_page_assets)
            
            print(f"  발견된 에셋: {len(all_page_assets)}개")
            
            # 에셋 다운로드 (같은 도메인만)
            for asset_url in all_page_assets:
                if asset_url and asset_url not in self.downloaded_assets:
                    if self.is_same_domain(asset_url):
                        file_path = self.get_file_path(asset_url, is_asset=True)
                        self.download_file(asset_url, file_path)
            
            # HTML 저장 (로컬 경로로 수정)
            html_content = self.rewrite_urls(html_content, url)
            
            file_path = self.get_file_path(url)
            with open(file_path, 'w', encoding='utf-8') as f:
                f.write(html_content)
            
            print(f"  저장됨: {file_path}")
            
        except Exception as e:
            print(f"  페이지 처리 실패: {e}")
            import traceback
            traceback.print_exc()
    
    def rewrite_urls(self, html_content, page_url):
        """HTML 내 URL을 로컬 경로로 변경"""
        soup = BeautifulSoup(html_content, 'html.parser')
        current_page_path = self.get_file_path(page_url)
        
        # CSS 파일
        for link in soup.find_all('link', rel='stylesheet', href=True):
            href = link.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized and self.is_same_domain(normalized):
                    file_path = self.get_file_path(normalized, is_asset=True)
                    rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                    link['href'] = rel_path
        
        # JavaScript 파일
        for script in soup.find_all('script', src=True):
            src = script.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized and self.is_same_domain(normalized):
                    file_path = self.get_file_path(normalized, is_asset=True)
                    rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                    script['src'] = rel_path
        
        # 이미지
        for img in soup.find_all('img', src=True):
            src = img.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized and self.is_same_domain(normalized):
                    file_path = self.get_file_path(normalized, is_asset=True)
                    rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                    img['src'] = rel_path
        
        # favicon 링크
        for link in soup.find_all('link', rel=['icon', 'shortcut icon', 'apple-touch-icon'], href=True):
            href = link.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized and self.is_same_domain(normalized):
                    file_path = self.get_file_path(normalized, is_asset=True)
                    rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                    link['href'] = rel_path
        
        # 링크
        for a in soup.find_all('a', href=True):
            href = a.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized and self.is_same_domain(normalized):
                    file_path = self.get_file_path(normalized)
                    rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                    a['href'] = rel_path
        
        return str(soup)
    
    def clone(self):
        """웹사이트 클론 시작"""
        print(f"클론 시작: {self.base_url}")
        print(f"출력 디렉토리: {self.output_dir}")
        print("=" * 60)
        
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True)
            context = browser.new_context()
            page = context.new_page()
            
            for url in PAGES_TO_CLONE:
                self.process_page_with_playwright(url, page)
                time.sleep(1)
            
            browser.close()
        
        print("\n" + "=" * 60)
        print(f"클론 완료!")
        print(f"총 {len(PAGES_TO_CLONE)} 페이지 처리됨")
        print(f"총 {len(self.downloaded_assets)} 에셋 다운로드됨")
        print(f"총 {len(self.all_assets)} 에셋 발견됨")

if __name__ == '__main__':
    cloner = WebsiteCloner('https://bbanana.ai', '@clone')
    cloner.clone()

