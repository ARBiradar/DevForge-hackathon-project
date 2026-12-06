from dataclasses import dataclass


@dataclass
class LineItem:
    sku: str
    unit_price: float
    quantity: int


def calculate_subtotal(items: list[LineItem]) -> float:
    if not items:
        return 0.0
    total = 0.0
    for item in items:
        if item.quantity <= 0 or item.unit_price < 0:
            raise ValueError("Invalid line item")
        total += item.unit_price * item.quantity
    return round(total, 2)


def calculate_total(items: list[LineItem], tax_rate: float = 0.08) -> float:
    if tax_rate < 0:
        raise ValueError("Tax rate cannot be negative")
    subtotal = calculate_subtotal(items)
    return round(subtotal * (1.0 + tax_rate), 2)
