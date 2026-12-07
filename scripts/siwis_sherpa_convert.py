"""Convertit un modèle Piper 1.5 pour sherpa-onnx 1.13.4 (ADR-031).

Usage : siwis_sherpa_convert.py <modèle .onnx> <config .onnx.json> <dossier de sortie>

Ajoute au modèle les métadonnées que sherpa-onnx lit, et écrit tokens.txt. Bibliothèque
standard seule : les métadonnées sont ajoutées en fin de fichier, champ protobuf 14
(`ModelProto.metadata_props`) ; protobuf concatène les occurrences d'un champ répété.
"""
import json
import os
import sys


def varint(n: int) -> bytes:
    out = bytearray()
    while True:
        b = n & 0x7F
        n >>= 7
        out.append(b | 0x80 if n else b)
        if not n:
            return bytes(out)


def length_delimited(field: int, payload: bytes) -> bytes:
    return varint(field << 3 | 2) + varint(len(payload)) + payload


def metadata_entry(key: str, value: str) -> bytes:
    entry = length_delimited(1, key.encode()) + length_delimited(2, value.encode())
    return length_delimited(14, entry)


def main(model_path: str, config_path: str, out_dir: str) -> None:
    with open(config_path, encoding="utf-8") as f:
        config = json.load(f)
    with open(model_path, "rb") as f:
        model = f.read()
    # Les mêmes clés, dans le même ordre, que l'archive sherpa d'upmc.
    metadata = [
        ("model_type", "vits"),
        ("comment", "piper"),
        ("language", "French"),
        ("voice", config["espeak"]["voice"]),
        ("has_espeak", "1"),
        ("n_speakers", str(config["num_speakers"])),
        ("sample_rate", str(config["audio"]["sample_rate"])),
    ]
    with open(os.path.join(out_dir, os.path.basename(model_path)), "wb") as f:
        f.write(model + b"".join(metadata_entry(k, v) for k, v in metadata))

    # sherpa-onnx 1.13.4 refuse un jeton de plusieurs caractères : les groupes de
    # voyelles de Piper 1.5 (aɪ, aʊ…) sont retirés, espeak émet alors les deux voyelles.
    tokens = sorted(
        (ids[0], symbol) for symbol, ids in config["phoneme_id_map"].items() if len(symbol) == 1
    )
    with open(os.path.join(out_dir, "tokens.txt"), "w", encoding="utf-8", newline="\n") as f:
        for token_id, symbol in tokens:
            f.write(f"{symbol} {token_id}\n")


if __name__ == "__main__":
    main(*sys.argv[1:4])
