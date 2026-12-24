# syntax=docker/dockerfile:1
FROM python:3.12-slim AS build
ENV PIP_DISABLE_PIP_VERSION_CHECK=1 EASYOCR_MODULE_PATH=/opt/easyocr
RUN python -m venv /opt/venv
COPY requirements.txt .
# The CPU wheels avoid several gigabytes of CUDA libraries.
RUN --mount=type=cache,target=/root/.cache/pip \
    /opt/venv/bin/pip install -q torch torchvision --index-url https://download.pytorch.org/whl/cpu \
    && /opt/venv/bin/pip install -q -r requirements.txt
# Bake the OCR models into the image, so the container starts without internet access.
RUN /opt/venv/bin/python -c "import easyocr; easyocr.Reader(['tr', 'en'], gpu=False, verbose=False)"

FROM python:3.12-slim
# The backend uses the same uid, because both open files in the shared uploads volume.
RUN useradd --no-create-home --uid 10001 app && mkdir -p /data/uploads && chown app /data/uploads
COPY --from=build /opt/venv /opt/venv
COPY --from=build --chown=app /opt/easyocr /opt/easyocr
WORKDIR /app
COPY app.py ./
COPY worker worker
USER app
ENV PATH=/opt/venv/bin:$PATH PYTHONUNBUFFERED=1 PYTHONDONTWRITEBYTECODE=1 \
    EASYOCR_MODULE_PATH=/opt/easyocr STORAGE_ROOT=/data/uploads
HEALTHCHECK --interval=10s --timeout=5s --start-period=60s --retries=3 CMD ["python", "-m", "worker.liveness"]
CMD ["python", "app.py"]
