#!/usr/bin/env python3
"""
웹사이트 재귀적 클론 스크립트 (SPA 지원)
https://bbanana.ai/ 를 완벽하게 클론합니다.
"""

import os
import re
import json
import time
import requests
from urllib.parse import urljoin, urlparse, unquote
from pathlib import Path
from bs4 import BeautifulSoup
from collections import deque
import mimetypes
from playwright.sync_api import sync_playwright

class WebsiteCloner:
    def __init__(self, base_url, output_dir):
        self.base_url = base_url.rstrip('/')
        self.domain = urlparse(base_url).netloc
        self.output_dir = Path(output_dir)
        self.visited_urls = set()
        self.downloaded_assets = set()
        self.to_visit = deque([base_url])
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
        parsed = urlparse(url)
        return parsed.netloc == self.domain or parsed.netloc == '' or parsed.netloc == ''
    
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
            return self.output_dir / 'assets' / filename
        
        # 폰트 파일 처리
        if 'fonts.gstatic.com' in url or 'fonts.googleapis.com' in url:
            filename = os.path.basename(path)
            if not filename:
                filename = 'font.css'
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
            print(f"  다운로드 중: {url}")
            response = self.session.get(url, timeout=30, stream=True)
            response.raise_for_status()
            
            # 파일 저장
            file_path.parent.mkdir(parents=True, exist_ok=True)
            with open(file_path, 'wb') as f:
                for chunk in response.iter_content(chunk_size=8192):
                    f.write(chunk)
            
            self.downloaded_assets.add(url)
            return True
        except Exception as e:
            print(f"  다운로드 실패 {url}: {e}")
            return False
    
    def extract_assets_from_html(self, html_content, page_url):
        """HTML에서 모든 에셋 추출"""
        soup = BeautifulSoup(html_content, 'html.parser')
        assets = []
        
        # CSS 파일
        for link in soup.find_all('link', rel='stylesheet'):
            href = link.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized:
                    assets.append(normalized)
        
        # JavaScript 파일
        for script in soup.find_all('script', src=True):
            src = script.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized:
                    assets.append(normalized)
        
        # 이미지
        for img in soup.find_all('img', src=True):
            src = img.get('src')
            if src:
                normalized = self.normalize_url(src)
                if normalized:
                    assets.append(normalized)
        
        # favicon
        for link in soup.find_all('link', rel=['icon', 'shortcut icon', 'apple-touch-icon']):
            href = link.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized:
                    assets.append(normalized)
        
        # 인라인 스타일의 배경 이미지
        for style in soup.find_all(style=True):
            style_content = style.get('style', '')
            urls = re.findall(r'url\(["\']?([^"\']+)["\']?\)', style_content)
            for url in urls:
                normalized = self.normalize_url(url)
                if normalized:
                    assets.append(normalized)
        
        return assets
    
    def extract_links_from_html(self, html_content, page_url):
        """HTML에서 모든 링크 추출"""
        soup = BeautifulSoup(html_content, 'html.parser')
        links = []
        
        for a in soup.find_all('a', href=True):
            href = a.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized and self.is_same_domain(normalized) and normalized not in self.visited_urls:
                    links.append(normalized)
        
        return links
    
    def process_page_with_browser(self, url, page):
        """브라우저를 사용하여 페이지 처리"""
        if url in self.visited_urls:
            return
        
        print(f"\n처리 중: {url}")
        self.visited_urls.add(url)
        
        try:
            # 페이지 로드
            page.goto(url, wait_until='networkidle', timeout=60000)
            time.sleep(2)  # 추가 렌더링 시간
            
            # HTML 가져오기
            html_content = page.content()
            
            # 에셋 추출 및 다운로드
            assets = self.extract_assets_from_html(html_content, url)
            
            # 네트워크 요청에서 에셋 수집
            network_assets = []
            for request in page.context.request_log:
                req_url = request.url
                if any(ext in req_url for ext in ['.css', '.js', '.png', '.jpg', '.jpeg', '.gif', '.svg', '.woff', '.woff2', '.ttf', '.eot']):
                    normalized = self.normalize_url(req_url)
                    if normalized and self.is_same_domain(normalized):
                        network_assets.append(normalized)
            
            all_assets = list(set(assets + network_assets))
            
            for asset_url in all_assets:
                if asset_url and asset_url not in self.downloaded_assets:
                    file_path = self.get_file_path(asset_url, is_asset=True)
                    self.download_file(asset_url, file_path)
            
            # 링크 추출
            links = self.extract_links_from_html(html_content, url)
            for link in links:
                if link and link not in self.visited_urls:
                    self.to_visit.append(link)
            
            # HTML 저장 (로컬 경로로 수정)
            html_content = self.rewrite_urls(html_content, url)
            
            file_path = self.get_file_path(url)
            with open(file_path, 'w', encoding='utf-8') as f:
                f.write(html_content)
            
            print(f"  저장됨: {file_path}")
            
        except Exception as e:
            print(f"  페이지 처리 실패 {url}: {e}")
    
    def rewrite_urls(self, html_content, page_url):
        """HTML 내 URL을 로컬 경로로 변경"""
        soup = BeautifulSoup(html_content, 'html.parser')
        
        # CSS 파일
        for link in soup.find_all('link', rel='stylesheet', href=True):
            href = link.get('href')
            if href and self.is_same_domain(self.normalize_url(href)):
                file_path = self.get_file_path(self.normalize_url(href), is_asset=True)
                current_page_path = self.get_file_path(page_url)
                rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                link['href'] = rel_path
        
        # JavaScript 파일
        for script in soup.find_all('script', src=True):
            src = script.get('src')
            if src and self.is_same_domain(self.normalize_url(src)):
                file_path = self.get_file_path(self.normalize_url(src), is_asset=True)
                current_page_path = self.get_file_path(page_url)
                rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                script['src'] = rel_path
        
        # 이미지
        for img in soup.find_all('img', src=True):
            src = img.get('src')
            if src and self.is_same_domain(self.normalize_url(src)):
                file_path = self.get_file_path(self.normalize_url(src), is_asset=True)
                current_page_path = self.get_file_path(page_url)
                rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                img['src'] = rel_path
        
        # 링크
        for a in soup.find_all('a', href=True):
            href = a.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized and self.is_same_domain(normalized):
                    file_path = self.get_file_path(normalized)
                    current_page_path = self.get_file_path(page_url)
                    rel_path = os.path.relpath(file_path, current_page_path.parent).replace('\\', '/')
                    a['href'] = rel_path
        
        return str(soup)
    
    def clone(self):
        """웹사이트 클론 시작"""
        print(f"클론 시작: {self.base_url}")
        print(f"출력 디렉토리: {self.output_dir}")
        
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True)
            context = browser.new_context()
            page = context.new_page()
            
            # 요청 로그 활성화
            context.on('request', lambda request: None)
            
            while self.to_visit:
                url = self.to_visit.popleft()
                self.process_page_with_browser(url, page)
                time.sleep(1)  # 서버 부하 방지
            
            browser.close()
        
        print(f"\n클론 완료!")
        print(f"총 {len(self.visited_urls)} 페이지 처리됨")
        print(f"총 {len(self.downloaded_assets)} 에셋 다운로드됨")

if __name__ == '__main__':
    # 프로젝트 루트 기준으로 @clone 폴더에 저장
    # scripts/clone/clone_website.py -> scripts/clone -> scripts -> 프로젝트 루트
    script_dir = Path(__file__).parent  # scripts/clone
    project_root = script_dir.parent.parent  # 프로젝트 루트
    output_dir = project_root / '@clone'
    
    cloner = WebsiteCloner('https://bbanana.ai', str(output_dir))
    cloner.clone()
