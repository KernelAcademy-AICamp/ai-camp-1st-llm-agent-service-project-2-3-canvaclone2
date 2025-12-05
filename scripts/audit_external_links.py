#!/usr/bin/env python3
import re
import os

TARGET_FILE = "frontend/클론데이타/AI생성/assets/index-dhQQHgbl.js"

def extract_urls():
    if not os.path.exists(TARGET_FILE):
        print(f"File not found: {TARGET_FILE}")
        return

    with open(TARGET_FILE, 'r', encoding='utf-8') as f:
        content = f.read()

    # Find all http/https URLs
    # URLs might be inside quotes or backticks
    # Pattern: https?://[^\s"']+)
    pattern = re.compile(r'https?://[^"\'\s)]+')
    urls = pattern.findall(content)
    
    print(f"Found {len(urls)} external URLs:")
    for url in urls:
        print(url)

if __name__ == "__main__":
    extract_urls()

