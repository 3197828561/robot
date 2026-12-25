import json
from pathlib import Path
import tempfile
import unittest

from parameter_simulator import ParameterRobot, timestamp, valid_value


class ParameterSimulationTest(unittest.TestCase):
    def setUp(self):
        self.robot = ParameterRobot()
        self.serial = 0

    def request(self, action, params):
        self.serial += 1
        return json.dumps(dict(version="1.0", deviceId="crawler_sim_parameters", productType="crawler",
                               timestamp=timestamp(), reqId=str(self.serial), action=action, params=params))

    def update(self, name, value, kind="double"):
        return dict(nodeName="/mission_planner", parameterName=name, type=kind, value=value)

    def test_strict_eight_types_and_invalid_numeric_forms(self):
        for kind, value in [("bool", True), ("integer", -(2**63)), ("double", 0.3), ("string", "x"),
                            ("bool_array", [True]), ("integer_array", [2**63-1]),
                            ("double_array", [1, 0.2]), ("string_array", ["a"])]:
            self.assertTrue(valid_value(kind, value), kind)
        for value in [True, 1.0, 1e0, 2**63, -(2**63)-1, "1", None]:
            self.assertFalse(valid_value("integer", value))
        self.assertFalse(valid_value("double", float("inf")))
        self.assertFalse(valid_value("double", float("nan")))
        self.assertFalse(valid_value("integer_array", [1, False]))
        self.assertFalse(valid_value("unknown_array", []))

    def test_query_all_runtime_and_unknown_parameter(self):
        ack = self.robot.handle(self.request("get", dict(nodeName="/mission_planner", readRuntimeValues=True)))
        self.assertEqual(20, len(ack["parameters"]))
        self.assertTrue(all(x["runtimeValueValid"] for x in ack["parameters"]))
        self.assertEqual(24, len(ack["timestamp"]))
        ack = self.robot.handle(self.request("get", dict(nodeName="/mission_planner", parameterNames=["missing"])))
        self.assertEqual(["missing"], ack["unknownParameters"])

    def test_immediate_and_restart_are_both_success_and_runtime_differs_until_restart(self):
        ack = self.robot.handle(self.request("set", dict(updates=[self.update("travel_speed_mps", .3), self.update("garage.enabled", True, "bool")])))
        self.assertEqual("success", ack["ackStatus"])
        self.assertEqual(["APPLIED", "PENDING_RESTART"], [x["status"] for x in ack["results"]])
        query = lambda: self.robot.handle(self.request("get", dict(nodeName="/mission_planner", parameterNames=["garage.enabled"], readRuntimeValues=True)))["parameters"][0]
        self.assertEqual("PENDING_RESTART", query()["applyStatus"])
        self.assertFalse(query()["runtimeValue"])
        self.robot.restart()
        self.assertEqual("APPLIED", query()["applyStatus"])
        self.assertTrue(query()["runtimeValue"])

    def test_timeout_replay_uses_same_response_without_applying_twice(self):
        payload = self.request("set", dict(updates=[self.update("travel_speed_mps", .4)]))
        first = self.robot.handle(payload)  # Simulate dropping this ACK in transport.
        self.assertEqual(first, self.robot.handle(payload))
        self.assertEqual(1, self.robot.apply_count)
        changed = json.loads(payload)
        changed["params"]["updates"][0]["value"] = .5
        self.assertEqual("INVALID_PAYLOAD", self.robot.handle(json.dumps(changed))["errorCode"])
        self.assertEqual(1, self.robot.apply_count)

    def test_partial_failure_and_runtime_unavailable_are_distinct(self):
        for fault in ("UNAVAILABLE", "READBACK_FAILED", "PERSISTENCE_FAILED", "REJECTED"):
            self.robot.faults[("/mission_planner", "approach_speed_mps")] = fault
            ack = self.robot.handle(self.request("set", dict(updates=[self.update("travel_speed_mps", .3), self.update("approach_speed_mps", .2)])))
            self.assertEqual("failed", ack["ackStatus"])
            self.assertEqual("PARTIAL", ack["status"])
            self.assertEqual(fault, ack["results"][1]["status"])
        self.robot.faults[("/mission_planner", "travel_speed_mps")] = "UNAVAILABLE"
        ack = self.robot.handle(self.request("get", dict(nodeName="/mission_planner", parameterNames=["travel_speed_mps"], readRuntimeValues=True)))
        self.assertFalse(ack["parameters"][0]["runtimeValueValid"])

    def test_out_of_range_enum_and_unknown_parameter_are_rejected(self):
        updates = [self.update("travel_speed_mps", 3), self.update("planning_search_effort", "invalid", "string"), self.update("unknown", 1)]
        ack = self.robot.handle(self.request("set", dict(updates=updates)))
        self.assertTrue(all(x["status"] == "REJECTED" for x in ack["results"]))
        self.assertEqual(0, self.robot.apply_count)

    def test_persistence_survives_new_simulator_and_write_error_is_reported(self):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory)/"state.json"
            robot = ParameterRobot(state_path=path)
            payload = self.request("set", dict(updates=[self.update("travel_speed_mps", .4)]))
            self.assertEqual("APPLIED", robot.handle(payload)["status"])
            restored = ParameterRobot(state_path=path)
            self.assertEqual(.4, restored.configured[("/mission_planner", "travel_speed_mps")])
            broken = ParameterRobot(state_path=Path(directory)/"missing"/"state.json")
            self.assertEqual("PERSISTENCE_FAILED", broken.handle(payload)["results"][0]["status"])

    def test_device_isolation_and_payload_whitelist(self):
        with self.assertRaises(ValueError):
            ParameterRobot(device_id="crawler_00000001")
        payload = json.loads(self.request("get", dict(nodeName="/mission_planner")))
        payload["deviceId"] = "other"
        self.assertEqual("DEVICE_MISMATCH", self.robot.handle(json.dumps(payload))["errorCode"])
        payload["deviceId"] = "crawler_sim_parameters"
        payload["unexpected"] = True
        self.assertEqual("INVALID_PAYLOAD", self.robot.handle(json.dumps(payload))["errorCode"])


if __name__ == "__main__":
    unittest.main()
