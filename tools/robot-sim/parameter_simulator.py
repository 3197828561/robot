"""Isolated Robot parameter simulator for the 26.12.22 contract, not Robot firmware."""
import argparse
import copy
from datetime import datetime, timezone
import json
import math
from pathlib import Path
import re
import sys
import os
import queue
import subprocess
import threading
import time
import uuid


def timestamp():
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def valid_value(kind, value):
    if kind not in ("bool", "integer", "double", "string", "bool_array", "integer_array", "double_array", "string_array"):
        return False
    if kind.endswith("_array"):
        return type(value) is list and all(valid_value(kind[:-6], item) for item in value)
    if kind == "bool":
        return type(value) is bool
    if kind == "integer":
        return type(value) is int and -(2**63) <= value < 2**63
    if kind == "double":
        return type(value) in (int, float) and math.isfinite(value)
    if kind == "string":
        return type(value) is str
    return False


class ParameterRobot:
    def __init__(self, device_id="crawler_sim_parameters", product_type="crawler", schema=None, state_path=None):
        if not device_id.startswith(product_type + "_sim_"):
            raise ValueError("Use an isolated product_sim_ device; production device IDs are forbidden")
        self.device_id, self.product_type = device_id, product_type
        specs = schema if schema is not None else json.loads(Path(__file__).with_name("parameter-schema.json").read_text(encoding="utf-8"))
        self.schema = {(s["nodeName"], s["parameterName"]): s for s in specs}
        self.configured = {key: copy.deepcopy(spec["default"]) for key, spec in self.schema.items()}
        self.state_path = Path(state_path) if state_path else None
        if self.state_path and self.state_path.exists():
            for item in json.loads(self.state_path.read_text(encoding="utf-8")):
                key = item["nodeName"], item["parameterName"]
                if key in self.schema:
                    self.configured[key] = item["value"]
        self.runtime = copy.deepcopy(self.configured)
        self.cache = {}
        self.faults = {}
        self.apply_count = 0

    def restart(self):
        self.runtime = copy.deepcopy(self.configured)

    def envelope(self, request):
        return dict(version="1.0", deviceId=self.device_id, productType=self.product_type,
                    timestamp=timestamp(), reqId=request.get("reqId"), action=request.get("action"))

    def error(self, request, code):
        return dict(self.envelope(request), ackStatus="failed", status="REJECTED", errorCode=code, message=code)

    def handle(self, payload):
        request = json.loads(payload)
        if not isinstance(request, dict):
            return self.error({}, "INVALID_PAYLOAD")
        if request.get("version") != "1.0":
            return self.error(request, "UNSUPPORTED_VERSION")
        if request.get("deviceId") != self.device_id or request.get("productType") != self.product_type:
            return self.error(request, "DEVICE_MISMATCH")
        if request.get("action") not in ("get", "set"):
            return self.error(request, "UNSUPPORTED_ACTION")
        expected = {"version", "deviceId", "productType", "timestamp", "reqId", "action", "params"}
        if set(request) != expected or not isinstance(request["reqId"], str) or not request["reqId"]:
            return self.error(request, "INVALID_PAYLOAD")
        if not isinstance(request["timestamp"], str) or not re.fullmatch(r"\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z", request["timestamp"]):
            return self.error(request, "INVALID_PAYLOAD")
        cached = self.cache.get(request["reqId"])
        if cached:
            return copy.deepcopy(cached[1]) if cached[0] == payload else self.error(request, "INVALID_PAYLOAD")
        try:
            ack = self.get(request) if request["action"] == "get" else self.set(request)
        except (KeyError, TypeError, ValueError):
            ack = self.error(request, "INVALID_PAYLOAD")
        self.cache[request["reqId"]] = payload, copy.deepcopy(ack)
        return ack

    def get(self, request):
        params = request["params"]
        if not isinstance(params, dict) or set(params) - {"nodeName", "parameterNames", "readRuntimeValues"}:
            raise ValueError()
        node = params["nodeName"]
        names = params.get("parameterNames", [name for n, name in self.schema if n == node])
        if not isinstance(node, str) or not node.startswith("/") or type(names) is not list:
            raise ValueError()
        if any(not isinstance(name, str) or not name.strip() for name in names):
            raise ValueError()
        read = params.get("readRuntimeValues", False)
        if type(read) is not bool:
            raise ValueError()
        values, unknown = [], []
        for name in names:
            key = node, name
            spec = self.schema.get(key)
            if spec is None:
                unknown.append(name)
                continue
            fault = self.faults.get(key)
            status = "UNAVAILABLE" if fault == "UNAVAILABLE" else (
                "APPLIED" if self.configured[key] == self.runtime[key] else
                "PENDING_RESTART" if spec["applyPolicy"] == "restart" else "INCONSISTENT")
            readable = read and status != "UNAVAILABLE"
            values.append(dict(nodeName=node, parameterName=name, type=spec["type"], applyPolicy=spec["applyPolicy"],
                               applyStatus=status, configuredValue=self.configured[key], runtimeValueValid=readable,
                               runtimeValue=self.runtime[key] if readable else None, error=fault or ""))
        return dict(self.envelope(request), ackStatus="success", status="SUCCESS", message="ok", errorCode=None,
                    parameters=values, unknownParameters=unknown)

    def set(self, request):
        params = request["params"]
        if not isinstance(params, dict) or set(params) != {"updates"} or type(params["updates"]) is not list or not params["updates"]:
            raise ValueError()
        for update in params["updates"]:
            if set(update) != {"nodeName", "parameterName", "type", "value"} or not valid_value(update["type"], update["value"]):
                raise ValueError()
        results = []
        for update in params["updates"]:
            key = update["nodeName"], update["parameterName"]
            spec, value = self.schema.get(key), update["value"]
            state = "APPLIED"
            if spec is None or spec["type"] != update["type"]:
                state = "REJECTED"
            elif ("min" in spec and value < spec["min"]) or ("max" in spec and value > spec["max"]):
                state = "REJECTED"
            elif "enum" in spec and value not in spec["enum"]:
                state = "REJECTED"
            elif key in self.faults:
                state = self.faults[key]
            else:
                next_values = dict(self.configured)
                next_values[key] = copy.deepcopy(value)
                try:
                    if self.state_path:
                        content = [dict(nodeName=n, parameterName=p, value=v) for (n, p), v in next_values.items()]
                        self.state_path.write_text(json.dumps(content), encoding="utf-8")
                    self.configured = next_values
                    self.apply_count += 1
                    if spec["applyPolicy"] == "restart":
                        state = "PENDING_RESTART"
                    else:
                        self.runtime[key] = copy.deepcopy(value)
                except OSError:
                    state = "PERSISTENCE_FAILED"
            readable = state == "APPLIED"
            results.append(dict(nodeName=key[0], parameterName=key[1], type=update["type"],
                                applyPolicy=spec["applyPolicy"] if spec else None, status=state,
                                requestedValue=value, runtimeValueValid=readable,
                                runtimeValue=self.runtime.get(key) if readable else None, message=state))
        success = all(r["status"] in ("APPLIED", "PENDING_RESTART") for r in results)
        status = ("PENDING_RESTART" if any(r["status"] == "PENDING_RESTART" for r in results) else "APPLIED") if success else "PARTIAL"
        return dict(self.envelope(request), ackStatus="success" if success else "failed", status=status,
                    errorCode=None if success else "PARAM_REQUEST_FAILED", results=results)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--device-id", default="crawler_sim_parameters")
    parser.add_argument("--state", help="Optional local simulation state file")
    parser.add_argument("--mqtt-config", help="Explicit ignored JSON config with mqtt host/port/user/password and product_sim_ deviceId")
    parser.add_argument("--mosquitto-dir", default=os.getenv("MOSQUITTO_DIR", "C:/Program Files/Mosquitto"))
    parser.add_argument("--seconds", type=int, default=60, help="Bounded MQTT session duration")
    parser.add_argument("--drop-first-set-ack", action="store_true", help="Simulate a lost reply; retransmissions still get cached ACK")
    args = parser.parse_args()
    if args.mqtt_config:
        run_mqtt(args)
        return
    robot = ParameterRobot(device_id=args.device_id, state_path=args.state)
    for line in sys.stdin:
        if line.strip():
            print(json.dumps(robot.handle(line.strip()), ensure_ascii=False), flush=True)


def run_mqtt(args):
    config = json.loads(Path(args.mqtt_config).read_text(encoding="utf-8-sig"))["mqtt"]
    robot = ParameterRobot(device_id=config["deviceId"], product_type=config.get("productType", "crawler"), state_path=args.state)
    if not 1 <= args.seconds <= 3600:
        raise ValueError("MQTT simulation duration must be 1..3600 seconds")
    prefix = "device/" + robot.product_type + "/" + robot.device_id
    suffix = ".exe" if os.name == "nt" else ""
    common = ["-h", config["host"], "-p", str(config.get("port", 1883))]
    if config.get("username"):
        common += ["-u", config["username"], "-P", config.get("password", "")]
    pub = str(Path(args.mosquitto_dir)/("mosquitto_pub" + suffix))
    sub = str(Path(args.mosquitto_dir)/("mosquitto_sub" + suffix))
    def publish(topic, value):
        try:
            subprocess.run([pub, *common, "-q", "1", "-t", prefix + "/" + topic, "-s"],
                           input=json.dumps(value), capture_output=True, text=True, check=True, timeout=10)
        except (subprocess.SubprocessError, OSError):
            raise RuntimeError("MQTT publish failed; verify local broker and configured credentials") from None
    inbox = queue.Queue()
    subscribed = threading.Event()
    ready_token = str(uuid.uuid4())
    process = subprocess.Popen([sub, *common, "-W", str(args.seconds + 5), "-q", "1", "-t", prefix + "/param", "-t", prefix + "/_sim_ready", "-F", "%t %p"],
                               stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, encoding="utf-8")
    def read():
        for line in process.stdout:
            topic, payload = line.strip().split(" ", 1)
            if topic == prefix + "/_sim_ready":
                if payload == json.dumps(ready_token):
                    subscribed.set()
            elif topic == prefix + "/param":
                inbox.put(payload)
    thread = threading.Thread(target=read, daemon=True)
    thread.start()
    deadline, next_heartbeat = time.monotonic() + args.seconds, 0.0
    dropped = set()
    try:
        ready_deadline = time.monotonic() + 5
        while not subscribed.is_set():
            publish("_sim_ready", ready_token)
            if not subscribed.wait(timeout=.1) and time.monotonic() > ready_deadline:
                raise RuntimeError("MQTT simulation subscription did not receive its readiness probe")
        while time.monotonic() < deadline:
            if process.poll() is not None:
                raise RuntimeError("MQTT subscriber stopped; verify broker and configured credentials")
            if time.monotonic() >= next_heartbeat:
                publish("heartbeat", dict(robot.envelope({}), online=True))
                next_heartbeat = time.monotonic() + 2
            try:
                payload = inbox.get(timeout=.1)
            except queue.Empty:
                continue
            try:
                ack = robot.handle(payload)
            except (ValueError, TypeError):
                print("Ignored malformed simulation request", flush=True)
                continue
            if args.drop_first_set_ack and ack.get("action") == "set" and ack["reqId"] not in dropped:
                dropped.add(ack["reqId"])
                print("Simulated lost set ACK", flush=True)
            else:
                publish("param_ack", ack)
                print(json.dumps(dict(event="parameter_ack", reqId=ack["reqId"], status=ack["status"])), flush=True)
    finally:
        process.terminate()
        try:
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()


if __name__ == "__main__":
    main()
