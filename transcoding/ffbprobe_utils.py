import subprocess
import json

def probe_audio(file_path: str) -> dict:
    result = subprocess.run([
        "ffprobe",
        "-v", "quiet",
        "-of", "json",
        "-show_streams",
        "-select_streams", "a:0",  # assume the uploader is not gonna give a container with multiple streams
        file_path
    ], capture_output=True, text=True)

    data = json.loads(result.stdout)
    stream = data["streams"][0]

    return {
        "codec": stream.get("codec_name"),
        "bit_rate": int(stream.get("bit_rate", 0)),
        "sample_rate": stream.get("sample_rate"),
        "channels": stream.get("channels"),
    }


# the output is an Ogg file, so only these can be copied into it without re-encoding
COPYABLE_CODECS = {"opus", "vorbis"}
TARGET_BITRATE = 128_000

def should_transcode(probe: dict) -> bool:
    # everything else is re-encoded to Opus, whatever its bitrate
    return probe["codec"] not in COPYABLE_CODECS or probe["bit_rate"] > TARGET_BITRATE