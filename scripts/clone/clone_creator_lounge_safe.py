#!/usr/bin/env python3
"""
Creator Lounge 페이지만 안전하게 추가 클론하는 스크립트
기존 파일(이미 정제된 파일들)은 덮어쓰지 않습니다.
클론 완료 후 자동으로 정제 스크립트(clean_clone.py)를 실행합니다.
"""

import os
import re
import time
import requests
import subprocess
import sys
from urllib.parse import urljoin, urlparse, unquote
from pathlib import Path
from bs4 import BeautifulSoup
from playwright.sync_api import sync_playwright

# 타겟 페이지
PAGES_TO_CLONE = [
    'https://bbanana.ai/creator-lounge'
]

class SafeWebsiteCloner:
    def __init__(self, base_url, output_dir):
        self.base_url = base_url.rstrip('/')
        self.domain = urlparse(base_url).netloc
        self.output_dir = Path(output_dir)
        self.downloaded_assets = set()
        self.session = requests.Session()
        self.session.headers.update({
            'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36'
        })
        
        self.output_dir.mkdir(parents=True, exist_ok=True)
        (self.output_dir / 'assets').mkdir(exist_ok=True)
        (self.output_dir / 'fonts').mkdir(exist_ok=True)
        
    def is_same_domain(self, url):
        if not url: return False
        parsed = urlparse(url)
        return parsed.netloc == self.domain or parsed.netloc == '' or not parsed.netloc
    
    def normalize_url(self, url):
        if not url: return None
        if url.startswith('//'): url = 'https:' + url
        elif url.startswith('/'): url = self.base_url + url
        elif not url.startswith('http'): url = urljoin(self.base_url, url)
        return url.rstrip('/')
    
    def get_file_path(self, url, is_asset=False):
        parsed = urlparse(url)
        path = unquote(parsed.path)
        
        if path == '/' or path == '': return self.output_dir / 'index.html'
        
        if is_asset or '/assets/' in path or path.startswith('/assets'):
            filename = os.path.basename(path)
            if not filename: filename = 'index.html'
            if len(filename) > 200:
                import hashlib
                filename = hashlib.md5(filename.encode()).hexdigest() + os.path.splitext(filename)[1]
            return self.output_dir / 'assets' / filename
        
        if 'fonts.gstatic.com' in url or 'fonts.googleapis.com' in url:
            filename = os.path.basename(path)
            if not filename: filename = 'font.css'
            if '?' in filename: filename = filename.split('?')[0]
            return self.output_dir / 'fonts' / filename
        
        if path.endswith('/'): path = path.rstrip('/') + '/index.html'
        elif not os.path.splitext(path)[1]: path = path + '/index.html'
        
        path = path.lstrip('/')
        file_path = self.output_dir / path
        file_path.parent.mkdir(parents=True, exist_ok=True)
        return file_path
    
    def download_file(self, url, file_path):
        if url in self.downloaded_assets: return True
        
        # SAFETY CHECK: 파일이 이미 존재하면 건너뜀 (정제된 파일 보호)
        if file_path.exists() and file_path.stat().st_size > 0:
            print(f"    건너뜀 (이미 존재): {os.path.basename(str(file_path))}")
            return True
        
        try:
            print(f"    다운로드: {os.path.basename(str(file_path))}")
            response = self.session.get(url, timeout=30, stream=True)
            response.raise_for_status()
            with open(file_path, 'wb') as f:
                for chunk in response.iter_content(chunk_size=8192):
                    f.write(chunk)
            self.downloaded_assets.add(url)
            return True
        except Exception as e:
            print(f"    다운로드 실패: {e}")
            return False
            
    def extract_all_assets(self, html_content):
        soup = BeautifulSoup(html_content, 'html.parser')
        assets = set()
        
        for tag, attr in [('link', 'href'), ('script', 'src'), ('img', 'src'), ('video', 'src'), ('source', 'src')]:
            for element in soup.find_all(tag, **{attr: True}):
                val = element.get(attr)
                normalized = self.normalize_url(val)
                if normalized: assets.add(normalized)
                
        for tag in soup.find_all(style=True):
            urls = re.findall(r'url\(["\']?([^"\']+)["\']?\)', tag.get('style', ''))
            for url in urls:
                normalized = self.normalize_url(url)
                if normalized: assets.add(normalized)
                
        for meta in soup.find_all('meta', property=True):
            if 'image' in meta.get('property', '').lower():
                normalized = self.normalize_url(meta.get('content'))
                if normalized: assets.add(normalized)
                
        return list(assets)

    def rewrite_urls(self, html_content, page_url):
        soup = BeautifulSoup(html_content, 'html.parser')
        current_page_path = self.get_file_path(page_url)
        
        def update_link(element, attr, is_asset=False):
            val = element.get(attr)
            if val:
                normalized = self.normalize_url(val)
                if normalized and self.is_same_domain(normalized):
                    target_path = self.get_file_path(normalized, is_asset)
                    try:
                        rel_path = os.path.relpath(target_path, current_page_path.parent).replace('\\', '/')
                        element[attr] = rel_path
                    except ValueError: pass

        for link in soup.find_all('link', rel='stylesheet', href=True): update_link(link, 'href', True)
        for script in soup.find_all('script', src=True): update_link(script, 'src', True)
        for img in soup.find_all('img', src=True): update_link(img, 'src', True)
        for link in soup.find_all('link', rel=['icon', 'shortcut icon'], href=True): update_link(link, 'href', True)
        for a in soup.find_all('a', href=True): update_link(a, 'href')
        
        return str(soup)

    def clone(self):
        print(f"안전 클론 시작: {self.base_url}")
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True)
            page = browser.new_page()
            
            for url in PAGES_TO_CLONE:
                print(f"\n처리 중: {url}")
                try:
                    page.goto(url, wait_until='networkidle', timeout=60000)
                    time.sleep(3)
                    content = page.content()
                    
                    # 에셋 다운로드
                    assets = self.extract_all_assets(content)
                    print(f"  발견된 에셋: {len(assets)}개")
                    for asset in assets:
                        if self.is_same_domain(asset):
                            self.download_file(asset, self.get_file_path(asset, is_asset=True))
                            
                    # HTML 저장
                    content = self.rewrite_urls(content, url)
                    file_path = self.get_file_path(url)
                    
                    with open(file_path, 'w', encoding='utf-8') as f:
                        f.write(content)
                    print(f"  저장됨: {file_path}")
                    
                except Exception as e:
                    print(f"  실패: {e}")
            
            browser.close()
        print("완료")

def run_cleanup(target_dir):
    """정제 스크립트 실행"""
    script_dir = os.path.dirname(os.path.abspath(__file__))
    # scripts/clone/ -> scripts/
    parent_dir = os.path.dirname(script_dir) 
    clean_script = os.path.join(parent_dir, "clean_clone.py")
    
    if os.path.exists(clean_script):
        print("\n[자동 실행] 소스 정제 작업을 시작합니다...")
        try:
            subprocess.run([sys.executable, clean_script, str(target_dir)], check=True)
            print("정제 작업 완료")
        except subprocess.CalledProcessError as e:
            print(f"정제 작업 중 오류 발생: {e}")
    else:
        print(f"정제 스크립트를 찾을 수 없습니다: {clean_script}")

if __name__ == '__main__':
    target_dir = 'frontend/클론데이타/바나나사이트'
    cloner = SafeWebsiteCloner('https://bbanana.ai', target_dir)
    cloner.clone()
    
    # 클론 후 자동으로 정제 스크립트 실행
    run_cleanup(cloner.output_dir)
