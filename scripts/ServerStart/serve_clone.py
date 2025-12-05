#!/usr/bin/env python3
import http.server
import socketserver
import os
import webbrowser
import subprocess
import time
import sys
from pathlib import Path

PORT = 8000
DIRECTORY = "frontend/클론데이타/바나나사이트"

def kill_port(port):
    """Kill any process running on the specified port"""
    import platform
    is_windows = platform.system() == 'Windows'
    
    try:
        if is_windows:
            # Windows: Use netstat and taskkill
            cmd = f'netstat -ano | findstr ":{port}" | findstr "LISTENING"'
            result = subprocess.check_output(cmd, shell=True).decode().strip()
            if result:
                # Extract PID (last column)
                lines = result.split('\n')
                for line in lines:
                    parts = line.split()
                    if len(parts) >= 5:
                        pid = parts[-1]
                        print(f"Port {port} is in use by PID {pid}. Killing it...")
                        subprocess.run(f'taskkill /F /PID {pid}', shell=True)
                        time.sleep(1)
                        print(f"Process {pid} killed.")
                return True
        else:
            # Linux/Mac: Use lsof
            cmd = f"lsof -i :{port} -t"
            pid = subprocess.check_output(cmd, shell=True).decode().strip()
            
            if pid:
                print(f"Port {port} is in use by PID {pid}. Killing it...")
                subprocess.run(f"kill -9 {pid}", shell=True)
                time.sleep(1)
                print(f"Process {pid} killed.")
                return True
    except subprocess.CalledProcessError:
        # No process found using the port
        pass
    except Exception as e:
        print(f"Error killing process on port {port}: {e}")
    return False

class Handler(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *args, **kwargs):
        super().__init__(*args, directory=DIRECTORY, **kwargs)

    def end_headers(self):
        # Enable CORS for local testing
        self.send_header('Access-Control-Allow-Origin', '*')
        self.send_header('Cache-Control', 'no-store, no-cache, must-revalidate')
        super().end_headers()

def run_server():
    # Kill existing process on port
    kill_port(PORT)

    # Change to project root if we are in scripts directory
    script_path = Path(__file__).resolve()
    # Adjust based on where the script is located relative to project root
    # 스크립트가 scripts/ServerStart/에 있으므로 1단계 위로
    if script_path.parent.name == 'ServerStart':
        project_root = script_path.parent.parent
    elif script_path.parent.name == 'scripts':
        project_root = script_path.parent.parent
    elif script_path.parent.name == 'clone': # /scripts/clone/
         project_root = script_path.parent.parent.parent
    else:
        project_root = os.getcwd()

    os.chdir(project_root)
    
    if not os.path.exists(DIRECTORY):
        print(f"Error: Directory {DIRECTORY} not found.")
        print(f"Current directory: {os.getcwd()}")
        return

    print(f"Serving cloned website at http://localhost:{PORT}")
    print(f"Serving directory: {os.path.abspath(DIRECTORY)}")
    
    try:
        # Allow address reuse
        socketserver.TCPServer.allow_reuse_address = True
        with socketserver.TCPServer(("", PORT), Handler) as httpd:
            print("Server started successfully.")
            # Open browser automatically
            webbrowser.open(f"http://localhost:{PORT}")
            httpd.serve_forever()
    except Exception as e:
        print(f"Failed to start server: {e}")
        sys.exit(1)

if __name__ == "__main__":
    run_server()
