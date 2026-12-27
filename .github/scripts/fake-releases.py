import hashlib, http.server, json, os, sys

root, port = sys.argv[1], int(sys.argv[2])


class H(http.server.SimpleHTTPRequestHandler):
    def __init__(self, *a):
        super().__init__(*a, directory=root)

    def do_GET(self):
        if self.path != '/releases':
            return super().do_GET()
        assets = [{'name': n, 'size': os.path.getsize(os.path.join(root, n)), 'browser_download_url': f'http://127.0.0.1:{port}/{n}',
                   'digest': 'sha256:' + hashlib.sha256(open(os.path.join(root, n), 'rb').read()).hexdigest()} for n in os.listdir(root)]
        body = json.dumps([{'tag_name': 'desktop-v1.0.60000', 'assets': assets}]).encode()
        self.send_response(200)
        self.send_header('Content-Length', str(len(body)))
        self.end_headers()
        self.wfile.write(body)


http.server.ThreadingHTTPServer(('127.0.0.1', port), H).serve_forever()
