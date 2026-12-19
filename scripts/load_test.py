#!/usr/bin/env python3
"""Open N authenticated connections; check rooms, ticks and PING RTT."""
import argparse
import concurrent.futures
import json
import socket
import time
import urllib.request
import uuid

p = argparse.ArgumentParser()
p.add_argument("--count", type=int, default=50)
p.add_argument("--api", default="http://127.0.0.1:8080")
p.add_argument("--host", default="127.0.0.1")
p.add_argument("--port", type=int, default=9000)
a = p.parse_args()
if a.count < 2 or a.count > 200:
    p.error("count must be 2..200")

def register(i):
    payload = json.dumps({"username": "load_" + uuid.uuid4().hex[:12], "password": "loadPassword123"}).encode()
    req = urllib.request.Request(a.api+"/auth/register", data=payload, headers={"Content-Type":"application/json"})
    with urllib.request.urlopen(req, timeout=30) as res:
        return json.load(res)["token"]

def send(sock, typ, **data):
    sock.sendall((json.dumps(dict(type=typ, **data))+"\n").encode())

with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
    tokens = list(pool.map(register, range(a.count)))

def player(token, barrier):
    with socket.create_connection((a.host,a.port), timeout=8) as sock:
        with sock.makefile("rb") as stream:
            send(sock,"AUTH",token=token)
            msg=json.loads(stream.readline())
            assert msg["type"]=="AUTH_OK",msg
            barrier.wait(timeout=20)
            send(sock,"JOIN")
            start=time.monotonic()
            send(sock,"PING")
            rtt=None
            states=0
            until=start+8
            while time.monotonic()<until:
                msg=json.loads(stream.readline())
                if msg["type"]=="PONG" and rtt is None:
                    rtt=(time.monotonic()-start)*1000
                if msg["type"]=="STATE":
                    states+=1
            assert rtt is not None and states>=40,(rtt,states)
            return rtt,states

import threading
barrier=threading.Barrier(a.count)
with concurrent.futures.ThreadPoolExecutor(max_workers=a.count) as pool:
    results=list(pool.map(lambda token:player(token,barrier),tokens))
latencies=sorted(r[0] for r in results)
print(f"Connections: {len(results)}; PING median: {latencies[len(latencies)//2]:.1f} ms; max: {max(latencies):.1f} ms")
print(f"State messages per client / 8 sec: {min(r[1] for r in results)}..{max(r[1] for r in results)}")
print("PASS: authenticated connections and state messages. RTT target 200 ms:",max(latencies)<=200)
