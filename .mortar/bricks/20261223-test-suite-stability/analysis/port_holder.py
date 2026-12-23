import http.server
class H(http.server.BaseHTTPRequestHandler):
    def r(s):
        b=b'404 page not found\n'; s.send_response(404 if s.path.endswith('x') else 200); s.send_header('Content-Type','text/plain; charset=utf-8'); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    do_POST=do_GET=r
    def log_message(s,*a): pass
http.server.HTTPServer(('127.0.0.1',47391),H).serve_forever()
