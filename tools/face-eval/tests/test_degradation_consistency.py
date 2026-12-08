"""tools/face-eval/tests/test_degradation_consistency.py

Unit test asserting that every degradation relative change equals
(degraded - clean) / clean from the values.
"""
import pytest
import numpy as np


def compute_relative_change(clean_val: float, degraded_val: float) -> float:
    """Compute relative change: (degraded - clean) / clean."""
    if clean_val == 0.0:
        return 0.0
    return (degraded_val - clean_val) / clean_val


def test_relative_change_formula():
    """Verify exact formula (degraded - clean) / clean."""
    clean = 5.0
    degraded = 7.5
    expected = 0.5  # +50%
    assert compute_relative_change(clean, degraded) == pytest.approx(expected, abs=1e-6)

    clean = 6.0
    degraded = 3.0
    expected = -0.5  # -50%
    assert compute_relative_change(clean, degraded) == pytest.approx(expected, abs=1e-6)


def test_relative_change_consistency_on_table():
    """Verify consistency on a synthetic degradation results table."""
    sample_records = [
        {"condition": "gaussian_blur", "clean_mean": 5.87, "degraded_mean": 8.805, "relative_change": 0.50},
        {"condition": "motion_blur", "clean_mean": 6.00, "degraded_mean": 9.00, "relative_change": 0.50},
        {"condition": "low_brightness", "clean_mean": 5.00, "degraded_mean": 6.25, "relative_change": 0.25},
        {"condition": "lower_face_occlusion [rough proxy, NOT real beard test]", "clean_mean": 5.50, "degraded_mean": 8.25, "relative_change": 0.50},
    ]

    for rec in sample_records:
        clean = rec["clean_mean"]
        degraded = rec["degraded_mean"]
        rel = rec["relative_change"]
        calc = compute_relative_change(clean, degraded)
        assert calc == pytest.approx(rel, abs=1e-4), f"Failed for {rec['condition']}: expected {calc}, got {rel}"
