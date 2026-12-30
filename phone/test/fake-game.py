#!/usr/bin/env python3
"""Stands in for the mod's phone bridge (docs/phone.md): prints what arrives, and sends the state you type, such as: world afoot | world helm | menu | wheel | chat typing | editor | title"""
import json, socket, sys, threading, time
port = int(sys.argv[1]) if len(sys.argv) > 1 else 47811
ids = {"heavy": "Heavy move", "evade": "Evade (tap to sidestep, hold to brace)", "ability1": "Ability 1 (Lunge)", "ability2": "Ability 2 (Roar)", "ability3": "Ability 3 (Dash)",
       "style_ability": "Play-style ability", "stance": "Social stance", "actions": "Action wheel", "orders": "Order wheel", "journal": "Journal", "galaxy_map": "Galaxy map", "party": "Party",
       "skills": "Skills", "team": "Team menu", "ship_power": "Ship power", "boost": "Boost a ship", "cut_throttle": "Cut a ship's throttle", "look_around": "Look around without steering",
       "dock": "Dock with a ship, or undock", "give_up": "Give up while downed", "burrow": "Burrow", "leave_arena": "Leave an arena"}
hello = {"t": "hello", "v": 1, "mod": "fake", "caps": ["away"], "keys": [{"id": "key.primordia." + k, "name": n, "cat": "Primordia"} for k, n in ids.items()]}
state, client, counts = {"t": "state", "world": True, "screen": None, "kind": "world", "ctx": "afoot", "typing": False, "slot": 0, "gui": {"w": 427, "h": 240}}, None, {}


def send(m):
    if client:
        try: client.sendall((json.dumps(m) + "\n").encode())
        except OSError: pass


def commands():
    for line in sys.stdin:
        w = line.split()
        if not w: continue
        state.update(kind=w[0], ctx=w[1] if w[0] == "world" and len(w) > 1 else None, typing="typing" in w, screen=None if w[0] == "world" else "FakeScreen")
        send(state)


threading.Thread(target=commands, daemon=True).start()
s = socket.create_server(("127.0.0.1", port))
print("listening", port, flush=True)
while True:
    client, _ = s.accept()
    f = client.makefile("r", encoding="utf-8")
    try:
        first = json.loads(f.readline())
        print("hello ok" if first.get("t") == "hello" and first.get("token") else "BAD HELLO", flush=True)
        send(hello); send(state)
        for line in f:
            m = json.loads(line); t = m["t"]
            print(f"{time.time() % 1000:.3f}", line.strip(), flush=True)
            if t == "key" and m["id"].startswith("key.hotbar.") and m["down"]: state["slot"] = int(m["id"][-1]) - 1; send(state)
    except (OSError, ValueError) as e: print("error", e, flush=True)
    print("client gone", flush=True)
