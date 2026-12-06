import pytest
from billing.calculator import LineItem, calculate_subtotal, calculate_total


def test_subtotal_empty():
    assert calculate_subtotal([]) == 0.0


def test_subtotal_multiple():
    items = [LineItem("A", 10.0, 2), LineItem("B", 5.5, 3)]
    assert calculate_subtotal(items) == 36.5


def test_invalid_quantity_raises():
    with pytest.raises(ValueError):
        calculate_subtotal([LineItem("A", 10.0, 0)])


def test_total_with_tax():
    assert calculate_total([LineItem("A", 100.0, 1)], tax_rate=0.10) == 110.0


def test_negative_tax_raises():
    with pytest.raises(ValueError):
        calculate_total([LineItem("A", 10.0, 1)], tax_rate=-0.01)
