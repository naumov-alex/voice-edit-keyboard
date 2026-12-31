"""Build the TinyASR ZIP accepted by TinyASRtype's offline model importer."""

import gzip
import hashlib
import shutil
import tempfile
import urllib.request
import zipfile
from pathlib import Path


FILES = (
    (
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/444b8ff/models/en-ru-uk.tzf.gz",
        "en-ru-uk.tzf",
        "78ab8bfdf294829dcc804ec9403283bb9ce4e69483ea59812c49ea5934b7ee69",
        True,
    ),
    (
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/444b8ff/models/tinylid.bin.gz",
        "tinylid.bin",
        "fd4535843d26625a3267b5ca269e145007c62188da718672930bb409653e64bc",
        True,
    ),
    (
        "https://raw.githubusercontent.com/snakers4/silero-vad/5cd7945676eb32225748052e2e6a0580e4686a08/src/silero_vad/data/silero_vad.onnx",
        "silero_vad_v6.onnx",
        "1a153a22f4509e292a94e67d6f9b85e8deb25b4988682b7e174c65279d8788e3",
        False,
    ),
)


def main():
    project = Path(__file__).resolve().parents[1]
    output = project / "build" / "tinyasr-en-ru-uk.zip"
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as temp:
        work = Path(temp)
        archive = work / output.name
        with zipfile.ZipFile(archive, "w", zipfile.ZIP_DEFLATED) as package:
            for url, name, expected, compressed in FILES:
                path = work / name
                with urllib.request.urlopen(url, timeout=60) as response, path.open("wb") as file:
                    if compressed:
                        with gzip.GzipFile(fileobj=response) as decoded:
                            shutil.copyfileobj(decoded, file)
                    else:
                        shutil.copyfileobj(response, file)
                if hashlib.sha256(path.read_bytes()).hexdigest() != expected:
                    raise ValueError(f"SHA-256 mismatch for {name}")
                package.write(path, name)
            package.write(project / "LICENSE", "TinyASR-LICENSE.txt")
            package.write(project / "devtools" / "licenses" / "silero-vad-LICENSE.txt", "Silero-VAD-LICENSE.txt")
            package.writestr(
                "NOTICE.txt",
                "TinyASR EN/RU/UK weights (GPL-3.0): https://huggingface.co/TelegramMessenger/TinyASR\n"
                "Silero VAD v6 (MIT): https://github.com/snakers4/silero-vad\n",
            )
        archive.replace(output)
    print(output)


if __name__ == "__main__":
    main()
