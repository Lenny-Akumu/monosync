"""Fake Messages API: asks for one tool call, then answers if the tool result came back."""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["content-length"])))
        last = body["messages"][-1]["content"]
        print(self.path, json.dumps(last, ensure_ascii=False)[:600], flush=True)
        done = isinstance(last, list) and last[0].get("type") == "tool_result" and not last[0].get("is_error")
        if done:
            stop, content = "end_turn", [{"type": "text", "text": "SMOKE-OK"}]
        else:
            stop = "tool_use"
            content = [
                {"type": "thinking", "thinking": "", "signature": "s"},
                {"type": "tool_use", "id": "tu_1", "name": "spending_summary", "input": {"from": "2026-01-01", "to": "2026-01-31"}},
            ]
        out = json.dumps({
            "id": "msg_1", "type": "message", "role": "assistant", "model": body["model"], "content": content,
            "stop_reason": stop, "stop_sequence": None, "usage": {"input_tokens": 1, "output_tokens": 1},
        }).encode()
        self.send_response(200)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)


HTTPServer(("127.0.0.1", 8791), Handler).serve_forever()
