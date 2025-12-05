#!/usr/bin/env python3
"""
고급 웹사이트 클론 스크립트
브라우저에서 렌더링된 HTML을 가져와 완벽하게 클론합니다.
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
import subprocess
import sys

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
            print(f"    다운로드: {url}")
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
            print(f"    다운로드 실패 {url}: {e}")
            return False
    
    def extract_all_assets(self, html_content, page_url):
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
    
    def extract_links(self, html_content, page_url):
        """HTML에서 모든 링크 추출"""
        soup = BeautifulSoup(html_content, 'html.parser')
        links = set()
        
        for a in soup.find_all('a', href=True):
            href = a.get('href')
            if href:
                normalized = self.normalize_url(href)
                if normalized and self.is_same_domain(normalized) and normalized not in self.visited_urls:
                    links.add(normalized)
        
        return list(links)
    
    def process_page(self, url):
        """페이지 처리 및 저장"""
        if url in self.visited_urls:
            return
        
        print(f"\n처리 중: {url}")
        self.visited_urls.add(url)
        
        try:
            response = self.session.get(url, timeout=30, allow_redirects=True)
            response.raise_for_status()
            
            html_content = response.text
            
            # 에셋 추출 및 다운로드
            assets = self.extract_all_assets(html_content, url)
            print(f"  발견된 에셋: {len(assets)}개")
            
            for asset_url in assets:
                if asset_url and asset_url not in self.downloaded_assets:
                    file_path = self.get_file_path(asset_url, is_asset=True)
                    self.download_file(asset_url, file_path)
            
            # 링크 추출
            links = self.extract_links(html_content, url)
            print(f"  발견된 링크: {len(links)}개")
            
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
        
        max_pages = 50  # 최대 페이지 수 제한
        page_count = 0
        
        while self.to_visit and page_count < max_pages:
            url = self.to_visit.popleft()
            self.process_page(url)
            page_count += 1
            time.sleep(0.5)  # 서버 부하 방지
        
        print("\n" + "=" * 60)
        print(f"클론 완료!")
        print(f"총 {len(self.visited_urls)} 페이지 처리됨")
        print(f"총 {len(self.downloaded_assets)} 에셋 다운로드됨")

if __name__ == '__main__':
    # 프로젝트 루트 기준으로 @clone 폴더에 저장
    # 경로 계산:
    #   Path(__file__) = scripts/clone/clone_website_advanced.py
    #   .parent = scripts/clone/
    #   .parent = scripts/
    #   .parent = 프로젝트 루트
    script_dir = Path(__file__).parent      # scripts/clone/
    project_root = script_dir.parent.parent # 프로젝트 루트
    output_dir = project_root / '@clone'   # 프로젝트 루트/@clone
    
    cloner = WebsiteCloner('https://bbanana.ai', str(output_dir))
    cloner.clone()

