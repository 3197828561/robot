"""Real loopback MQTT exchange. Requires installed Mosquitto broker/CLI tools."""
import json
import os
from pathlib import Path
import queue
import socket
import subprocess
import sys
import tempfile
import threading
import time
import unittest

from parameter_simulator import timestamp


MOSQUITTO = Path(os.getenv("MOSQUITTO_DIR", "C:/Program Files/Mosquitto"))
SUFFIX = ".exe" if os.name == "nt" else ""


@unittest.skipUnless((MOSQUITTO/("mosquitto" + SUFFIX)).exists(), "Mosquitto broker not installed")
class ParameterMqttTest(unittest.TestCase):
    def test_real_qos1_nonretained_exchange_lost_ack_retry_and_device_isolation(self):
        processes = []
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            with socket.socket() as sock:
                sock.bind(("127.0.0.1", 0))
                port = sock.getsockname()[1]
            (root/"broker.conf").write_text(f"listener {port} 127.0.0.1\nallow_anonymous true\npersistence false\n")
            (root/"mqtt.json").write_text(json.dumps({"mqtt": dict(host="127.0.0.1", port=port, deviceId="crawler_sim_parameters", productType="crawler")}))
            prefix = "device/crawler/crawler_sim_parameters"
            def spawn(args, **options):
                options.setdefault("stderr", subprocess.DEVNULL)
                proc = subprocess.Popen(args, **options)
                processes.append(proc)
                return proc
            inbox = queue.Queue()
            simulation_log = (root/"simulator.log").open("w", encoding="utf-8")
            try:
                broker = spawn([str(MOSQUITTO/("mosquitto"+SUFFIX)), "-c", str(root/"broker.conf")], stdout=subprocess.DEVNULL)
                deadline = time.monotonic()+5
                while True:
                    try:
                        with socket.create_connection(("127.0.0.1", port), .2):
                            break
                    except OSError:
                        if broker.poll() is not None or time.monotonic() > deadline:
                            self.fail("Isolated MQTT broker did not start")
                        time.sleep(.05)
                subscriber = spawn([str(MOSQUITTO/("mosquitto_sub"+SUFFIX)), "-h", "127.0.0.1", "-p", str(port),
                                    "-q", "1", "-t", prefix+"/heartbeat", "-t", prefix+"/param_ack", "-F", "%q %r %t %p"],
                                   stdout=subprocess.PIPE, text=True, encoding="utf-8")
                def read():
                    for line in subscriber.stdout:
                        inbox.put(line.strip().split(" ", 3))
                thread = threading.Thread(target=read, daemon=True)
                thread.start()
                simulator = spawn([sys.executable, str(Path(__file__).with_name("parameter_simulator.py")),
                       "--mqtt-config", str(root/"mqtt.json"), "--mosquitto-dir", str(MOSQUITTO),
                       "--seconds", "20", "--drop-first-set-ack"], stdout=simulation_log, stderr=subprocess.STDOUT)
                try:
                    ready = inbox.get(timeout=7)
                except queue.Empty:
                    self.fail((root/"simulator.log").read_text(encoding="utf-8"))
                self.assertEqual(prefix+"/heartbeat", ready[2])
                def publish(payload):
                    subprocess.run([str(MOSQUITTO/("mosquitto_pub"+SUFFIX)), "-h", "127.0.0.1", "-p", str(port),
                                    "-q", "1", "-t", prefix+"/param", "-s"], input=payload, text=True,
                                   capture_output=True, check=True, timeout=5)
                def ack(timeout=5):
                    until = time.monotonic()+timeout
                    while time.monotonic() < until:
                        try:
                            message = inbox.get(timeout=max(.001, until-time.monotonic()))
                        except queue.Empty:
                            return None
                        if message[2].endswith("/param_ack"):
                            self.assertEqual(["1", "0"], message[:2])
                            return json.loads(message[3])
                    return None
                request = dict(version="1.0", deviceId="crawler_sim_parameters", productType="crawler", timestamp=timestamp(),
                               reqId="transport_set_1", action="set", params={"updates": [dict(nodeName="/mission_planner",
                               parameterName="travel_speed_mps", type="double", value=.3)]})
                payload = json.dumps(request)
                publish(payload)
                self.assertIsNone(ack(.6), "The first set ACK should be deliberately dropped")
                publish(payload)
                reply = ack()
                self.assertIsNotNone(reply, (root/"simulator.log").read_text(encoding="utf-8"))
                self.assertEqual("APPLIED", reply["results"][0]["status"])
                publish(payload)
                self.assertEqual(reply, ack(), "Retry must return the original cached reply")
                request.update(reqId="transport_wrong_device", deviceId="other", action="get", params={"nodeName":"/mission_planner"})
                publish(json.dumps(request))
                self.assertEqual("DEVICE_MISMATCH", ack()["errorCode"])
            finally:
                for proc in reversed(processes):
                    if proc.poll() is None:
                        if os.name == "nt":
                            # Terminate the simulator's CLI child as well as the Python parent.
                            subprocess.run(["taskkill", "/PID", str(proc.pid), "/T", "/F"], capture_output=True)
                        else:
                            proc.terminate()
                        try:
                            proc.wait(timeout=3)
                        except subprocess.TimeoutExpired:
                            proc.kill()
                            proc.wait()
                    if proc.stdout:
                        proc.stdout.close()
                simulation_log.close()


if __name__ == "__main__":
    unittest.main()
