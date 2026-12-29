"""Fake AI server (Claude, OpenAI Responses, Chat Completions): one tool call, then an answer if its result came back."""
import json
from http.server import BaseHTTPRequestHandler, HTTPServer

ARGS = {"from": "2026-01-01", "to": "2026-01-31"}


RECEIPT = {
    "is_receipt": True, "store": "SMOKE-SHOP", "date": "2026-12-20", "time": "14:35", "paid": "card", "card_last4": "", "currency": "UAH", "total": 160.5,
    "items": [
        {"photo": 1, "again": False, "name": "Сир Гауда", "amount": 120.5, "category": ""}, {"photo": 1, "again": False, "name": "Мило", "amount": 20, "category": ""},
        {"photo": 2, "again": False, "name": "Мило", "amount": 20, "category": ""}, {"photo": 2, "again": False, "name": "Сік", "amount": 20, "category": ""},
    ],
}


COFFEE = {"kind": "expense", "amount": 100, "currency": "UAH", "name": "SMOKE-CAFE", "category": "", "account": "", "to_account": "", "date": "", "time": "", "comment": ""}

ANSWER = """SMOKE-OK: найпростіше зекономити на **підписках і розвагах**.

```chart
{"type":"stats","items":[{"label":"Витрачено","value":"6 413 ₴","note":"+7%"},{"label":"Можна зберегти","value":"1 100 ₴"}]}
```

## Куди пішли гроші

```chart
{"type":"donut","unit":"₴","items":[{"label":"Продукти","value":2740},{"label":"Розваги","value":847},{"label":"Послуги","value":650}]}
```

1. **Steam**: постав ліміт 400 ₴
2. **Підписки**: переглянь ті, якими не користуєшся

| Підписка | На місяць |
|---|---|
| ChatGPT | 21,96 € |
| Spotify | 149 ₴ |

> SMOKE-OK: почни з ліміту на розваги

```app
{"card":"Готівка","buttons":[{"do":"add","label":"Записати каву","amount":85,"name":"Кава"},{"do":"open","page":"budgets","label":"Бюджети"}]}
```"""


def claude(body):
    last = body["messages"][-1]["content"]
    if isinstance(last, list) and last[0].get("type") == "image":
        size = len(last[0]["source"]["data"])
        return f"image {size}", {
            "id": "msg_2", "type": "message", "role": "assistant", "model": body["model"],
            "content": [{"type": "text", "text": json.dumps(RECEIPT, ensure_ascii=False)}],
            "stop_reason": "end_turn", "stop_sequence": None, "usage": {"input_tokens": 1, "output_tokens": 1},
        }
    done = isinstance(last, list) and last[0].get("type") == "tool_result" and not last[0].get("is_error")
    order = "купив каву" in str(last) or done and "add_operation" in json.dumps(body["messages"][-2])
    content = [{"type": "text", "text": "Перевір, будь ласка."}] if done and order else [{"type": "text", "text": ANSWER}] if done else [
        {"type": "tool_use", "id": "tu_2", "name": "add_operation", "input": COFFEE},
    ] if order else [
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
    out = {"type": "message", "role": "assistant", "content": [{"type": "output_text", "text": ANSWER}]} if done else {
        "type": "function_call", "id": "f", "call_id": "c1", "name": "spending_summary", "arguments": json.dumps(ARGS)}
    return last, {"status": "completed", "output": [out]}


def chat(body):
    last = body["messages"][-1]
    done = last["role"] == "tool" and not last["content"].startswith("error")
    msg = {"role": "assistant", "content": ANSWER} if done else {"role": "assistant", "content": None, "tool_calls": [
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
