FROM python:3.12-slim

RUN useradd --create-home --uid 10001 devforge && mkdir -p /app && chown -R 10001:10001 /app
WORKDIR /app

COPY pyproject.toml .
RUN pip install --no-cache-dir fastapi uvicorn[standard] pydantic pytest coverage

COPY app ./app
USER 10001:10001
EXPOSE 8090
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8090"]
