"""Fake AI server (Claude, OpenAI Responses, Chat Completions): one tool call, then an answer if its result came back."""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer

ARGS = {"from": "2026-01-01", "to": "2026-01-31"}


def claude(body):
    last = body["messages"][-1]["content"]
    done = isinstance(last, list) and last[0].get("type") == "tool_result" and not last[0].get("is_error")
    content = [{"type": "text", "text": "SMOKE-OK"}] if done else [
        {"type": "thinking", "thinking": "", "signature": "s"},
        {"type": "tool_use", "id": "tu_1", "name": "spending_summary", "input": ARGS},
    ]
    return last, {
        "id": "msg_1", "type": "message", "role": "assistant", "model": body["model"], "content": content,
        "stop_reason": "end_turn" if done else "tool_use", "stop_sequence": None, "usage": {"input_tokens": 1, "output_tokens": 1},
    }


def responses(body):
    last = body["input"][-1]
    done = last.get("type") == "function_call_output" and not last["output"].startswith("error")
    out = {"type": "message", "role": "assistant", "content": [{"type": "output_text", "text": "SMOKE-OK"}]} if done else {
        "type": "function_call", "id": "f", "call_id": "c1", "name": "spending_summary", "arguments": json.dumps(ARGS)}
    return last, {"status": "completed", "output": [out]}


def chat(body):
    last = body["messages"][-1]
    done = last["role"] == "tool" and not last["content"].startswith("error")
    msg = {"role": "assistant", "content": "SMOKE-OK"} if done else {"role": "assistant", "content": None, "tool_calls": [
        {"id": "c1", "type": "function", "function": {"name": "spending_summary", "arguments": json.dumps(ARGS)}}]}
    return last, {"choices": [{"finish_reason": "stop" if done else "tool_calls", "message": msg}]}


class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        body = json.loads(self.rfile.read(int(self.headers["content-length"])))
        kind = {"/responses": responses, "/chat/completions": chat}.get(self.path, claude)
        last, reply = kind(body)
        print(self.path, json.dumps(last, ensure_ascii=False)[:600], flush=True)
        out = json.dumps(reply).encode()
        self.send_response(200)
        self.send_header("content-type", "application/json")
        self.send_header("content-length", str(len(out)))
        self.end_headers()
        self.wfile.write(out)


HTTPServer(("127.0.0.1", 8791), Handler).serve_forever()
