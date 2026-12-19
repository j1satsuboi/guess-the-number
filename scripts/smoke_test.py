#!/usr/bin/env python3
"""Local integration test: registration, JWT, TCP, two players, reconnect, result, rating."""
import json
import socket
import time
import urllib.request
import uuid
import argparse

parser = argparse.ArgumentParser()
parser.add_argument("--api", default="http://127.0.0.1:8080")
parser.add_argument("--host", default="127.0.0.1")
parser.add_argument("--port", type=int, default=9000)
args = parser.parse_args()

def request(path, data=None, token=None):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(args.api + path, data=json.dumps(data).encode() if data is not None else None, headers=headers)
    with urllib.request.urlopen(req, timeout=8) as response:
        return json.load(response)

def register():
    return request("/auth/register", {"username": "test_" + uuid.uuid4().hex[:12], "password": "testPassword123"})

class Client:
    def __init__(self, account):
        self.account = account
        self.sock = socket.create_connection((args.host, args.port), timeout=8)
        self.stream = self.sock.makefile("rb")
        self.send("AUTH", token=account["token"])
        self.wait(lambda m: m["type"] == "AUTH_OK")

    def send(self, kind, **data):
        self.sock.sendall((json.dumps(dict(type=kind, **data)) + "\n").encode())

    def wait(self, condition, timeout=12):
        end = time.monotonic() + timeout
        while time.monotonic() < end:
            line = self.stream.readline()
            if not line:
                raise RuntimeError("Connection closed")
            message = json.loads(line)
            if message["type"] == "ERROR":
                raise RuntimeError(message)
            if condition(message):
                return message
        raise TimeoutError("Expected message not received")

    def state(self, phase):
        return self.wait(lambda m: m["type"] == "STATE" and m["phase"] == phase)

    def close(self):
        self.stream.close()
        self.sock.close()

accounts = [register(), register()]
a, b = [Client(account) for account in accounts]
try:
    a.send("JOIN")
    b.send("JOIN")
    a.state("PLAYING")
    b.state("PLAYING")
    b.close()
    b = Client(accounts[1])
    restored = b.state("PLAYING")
    print("Reconnect OK:", restored["roomId"])
    low, high = 1, 100
    while low <= high:
        number = (low + high) // 2
        a.send("GUESS", number=number)
        reply = a.wait(lambda m: m["type"] == "HINT")
        if reply["hint"] == "CORRECT":
            break
        if reply["hint"] == "HIGHER":
            low = number + 1
        else:
            high = number - 1
        time.sleep(.25)
    result = a.state("FINISHED")["result"]
    assert result["winner"] == accounts[0]["username"], result
    assert b.state("FINISHED")["result"]["matchId"] == result["matchId"]
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline:
        profile = request("/users/me", token=accounts[0]["token"])
        if profile["wins"] == 1 and profile["rating"] == 10:
            break
        time.sleep(.3)
    else:
        raise AssertionError(profile)
    history = request("/matches/history", token=accounts[0]["token"])
    assert history[0]["matchId"] == result["matchId"], history
    print("PASS:", result, profile)
finally:
    a.close()
    b.close()
