#!/usr/bin/env python3
"""
Clone https://bbanana.ai/bbanana recursively with Playwright
Enhanced version that handles popups, full asset downloading, and CSS rewriting
"""

import os
import re
import time
import requests
from urllib.parse import urljoin, urlparse, unquote
from pathlib import Path
from bs4 import BeautifulSoup
from playwright.sync_api import sync_playwright

START_URL = 'https://bbanana.ai/bbanana'
OUTPUT_DIR = 'frontend/클론데이타/AI생성'
MAX_DEPTH = 2

class RecursiveCloner:
    def __init__(self, start_url, output_dir):
        self.start_url = start_url
        self.domain = urlparse(start_url).netloc
        self.output_dir = Path(output_dir)
        self.visited_urls = set()
        self.downloaded_assets = set()
        self.session = requests.Session()
        self.session.headers.update({
            'User-Agent': 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36'
        })
        
        # Initialize output directories
        self.output_dir.mkdir(parents=True, exist_ok=True)
        (self.output_dir / 'assets').mkdir(exist_ok=True)
        (self.output_dir / 'fonts').mkdir(exist_ok=True)
    
    def normalize_url(self, url, base_url):
        if not url: return None
        if url.startswith('data:') or url.startswith('blob:'): return None
        if url.startswith('//'): return 'https:' + url
        if url.startswith('/'): return urljoin(base_url, url)
        if not url.startswith('http'): return urljoin(base_url, url)
        return url.split('#')[0].rstrip('/')

    def is_target_domain(self, url):
        if not url: return False
        return urlparse(url).netloc == self.domain

    def get_file_path(self, url, is_asset=False):
        parsed = urlparse(url)
        path = unquote(parsed.path)
        
        # 1. Font handling (Priority)
        if 'fonts.gstatic.com' in url or 'fonts.googleapis.com' in url:
            filename = os.path.basename(path)
            # Handle google fonts css api
            if not filename or filename == 'css2': 
                filename = 'fonts.css'
            if not os.path.splitext(filename)[1] and 'googleapis' in url:
                filename += '.css'
            return self.output_dir / 'fonts' / filename

        if path == '/' or path == '':
            return self.output_dir / 'index.html'
        
        # 2. Asset handling
        if is_asset or '/assets/' in path or path.startswith('/assets') or path.endswith(('.css', '.js', '.png', '.jpg', '.jpeg', '.gif', '.svg', '.ico', '.woff', '.woff2', '.ttf')):
            filename = os.path.basename(path)
            if not filename: filename = 'asset_' + str(hash(url))
            if len(filename) > 200:
                import hashlib
                filename = hashlib.md5(filename.encode()).hexdigest() + os.path.splitext(filename)[1]
            return self.output_dir / 'assets' / filename
            
        # HTML pages
        if path.endswith('/'): path += 'index.html'
        elif not os.path.splitext(path)[1]: path += '/index.html'
        
        path = path.lstrip('/')
        return self.output_dir / path

    def download_asset(self, url, file_path):
        if url in self.downloaded_assets: return
        try:
            if not file_path.exists():
                res = self.session.get(url, stream=True, timeout=15)
                if res.status_code == 200:
                    file_path.parent.mkdir(parents=True, exist_ok=True)
                    with open(file_path, 'wb') as f:
                        for chunk in res.iter_content(8192): f.write(chunk)
                    
                    # If it's a CSS file, rewrite URLs inside it
                    if file_path.suffix == '.css':
                        self.rewrite_css(file_path, url)
                        
            self.downloaded_assets.add(url)
        except Exception as e:
            print(f"Failed to download {url}: {e}")

    def rewrite_css(self, file_path, base_url):
        try:
            with open(file_path, 'r', encoding='utf-8') as f:
                content = f.read()
            
            def replace_url(match):
                url = match.group(1)
                full_url = self.normalize_url(url, base_url)
                if not full_url: return match.group(0)
                
                # Determine target path
                target_path = self.get_file_path(full_url, is_asset=True)
                
                # Download referenced asset
                self.download_asset(full_url, target_path)
                
                # Calculate relative path from CSS file to asset
                try:
                    rel_path = os.path.relpath(target_path, file_path.parent).replace('\\', '/')
                    return f'url("{rel_path}")'
                except:
                    return match.group(0)

            # Regex for url(...)
            new_content = re.sub(r'url\((?![\'"]?(?:data:|http))[\'"]?([^\'"()]+)[\'"]?\)', replace_url, content)
            
            if new_content != content:
                with open(file_path, 'w', encoding='utf-8') as f:
                    f.write(new_content)
        except Exception as e:
            print(f"Error rewriting CSS {file_path}: {e}")

    def close_popups(self, page):
        """Attempt to close known popups/modals"""
        print("  Checking for popups...")
        selectors = [
            'button[aria-label="Close"]',
            'button[aria-label="닫기"]',
            '.close-button',
            '[class*="modal"] button',
            '[class*="popup"] button',
            'text=닫기',
            'text=Close',
            'text=X',
            'div:has-text("BLACK FRIDAY") button',
            'img[alt*="close"]'
        ]
        
        for selector in selectors:
            try:
                if page.is_visible(selector, timeout=500):
                    print(f"  Closing popup: {selector}")
                    page.click(selector)
                    time.sleep(0.5)
            except: pass

    def extract_and_download_assets(self, soup, page_url):
        assets = set()
        
        # 1. Extract from HTML
        tags = {
            'img': 'src', 'script': 'src', 'link': 'href', 
            'video': 'src', 'source': 'src'
        }
        for tag_name, attr in tags.items():
            for tag in soup.find_all(tag_name, **{attr: True}):
                val = tag.get(attr)
                # Skip preconnect
                if tag_name == 'link' and 'preconnect' in tag.get('rel', []): continue
                
                full_url = self.normalize_url(val, page_url)
                if full_url: assets.add(full_url)

        # 2. Extract from inline styles
        for tag in soup.find_all(style=True):
            urls = re.findall(r'url\(["\']?([^"\']+)["\']?\)', tag.get('style', ''))
            for u in urls:
                full_url = self.normalize_url(u, page_url)
                if full_url: assets.add(full_url)

        # 3. Download
        print(f"  Found {len(assets)} assets to process")
        for asset_url in assets:
            is_static = any(asset_url.lower().endswith(ext) for ext in 
                          ['.css', '.js', '.png', '.jpg', '.jpeg', '.gif', '.svg', '.woff', '.woff2', '.ttf', '.ico'])
            
            # Download if it's on same domain OR it's a static asset (CDN fonts/images)
            if self.is_target_domain(asset_url) or is_static or 'fonts.googleapis' in asset_url or 'fonts.gstatic' in asset_url:
                local_path = self.get_file_path(asset_url, is_asset=True)
                self.download_asset(asset_url, local_path)

    def rewrite_html(self, content, page_url):
        soup = BeautifulSoup(content, 'html.parser')
        current_dir = self.get_file_path(page_url).parent

        def rewrite(tag, attr):
            val = tag.get(attr)
            if not val: return
            
            # Skip preconnect
            if tag.name == 'link' and 'preconnect' in tag.get('rel', []): return

            full_url = self.normalize_url(val, page_url)
            if not full_url: return

            # Determine if target is asset or page
            is_asset = True
            if tag.name == 'a': is_asset = False
            
            if self.is_target_domain(full_url) or (is_asset and ('http' in full_url or 'fonts' in full_url)):
                # Use local path logic
                target_file = self.get_file_path(full_url, is_asset=is_asset)
                try:
                    rel_path = os.path.relpath(target_file, current_dir).replace('\\', '/')
                    tag[attr] = rel_path
                except: pass

        for tag in soup.find_all(['img', 'script', 'link', 'video', 'source', 'a']):
            attr = 'href' if tag.name in ['link', 'a'] else 'src'
            rewrite(tag, attr)

        return str(soup)

    def process_page(self, page, url, depth):
        if depth > MAX_DEPTH or url in self.visited_urls: return
        self.visited_urls.add(url)
        print(f"Processing ({depth}): {url}")

        try:
            page.goto(url, wait_until='networkidle', timeout=60000)
            time.sleep(2) # Wait for hydration
            
            # Handle popups
            self.close_popups(page)
            
            # Scroll
            page.evaluate("window.scrollTo(0, document.body.scrollHeight)")
            time.sleep(1)
            page.evaluate("window.scrollTo(0, 0)")
            
            content = page.content()
            soup = BeautifulSoup(content, 'html.parser')
            
            # Download assets
            self.extract_and_download_assets(soup, url)

            # Save HTML
            rewritten = self.rewrite_html(content, url)
            local_path = self.get_file_path(url)
            local_path.parent.mkdir(parents=True, exist_ok=True)
            with open(local_path, 'w', encoding='utf-8') as f:
                f.write(rewritten)

            # Recurse
            if depth < MAX_DEPTH:
                links = []
                for a in soup.find_all('a', href=True):
                    href = a.get('href')
                    full = self.normalize_url(href, url)
                    if full and self.is_target_domain(full) and full not in self.visited_urls:
                        links.append(full)
                
                for link in links:
                    self.process_page(page, link, depth + 1)

        except Exception as e:
            print(f"Error processing {url}: {e}")

    def run(self):
        with sync_playwright() as p:
            browser = p.chromium.launch(headless=True)
            context = browser.new_context(
                viewport={'width': 1920, 'height': 1080},
                user_agent='Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36'
            )
            page = context.new_page()
            self.process_page(page, self.start_url, 0)
            browser.close()

if __name__ == '__main__':
    cloner = RecursiveCloner(START_URL, OUTPUT_DIR)
    cloner.run()
