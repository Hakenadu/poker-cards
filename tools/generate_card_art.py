"""Generates artwork for every card from one photo via the OpenAI image edit API.

Usage:
    OPENAI_API_KEY=... python3 tools/generate_card_art.py PHOTO [--only H12,JR] [--force]

Writes app/src/main/assets/cards/<id>.jpg (S/H/D/C + 1..13, JB, JR, back), downscaled
for the app. Existing files are skipped unless --force is given, so the run can be resumed.
Model and size come from OPENAI_IMAGE_MODEL (default gpt-image-2.6-sunburst) and OPENAI_IMAGE_SIZE.
"""
import argparse, base64, io, json, os, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageOps

OUT_DIR = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "cards")
MODEL = os.environ.get("OPENAI_IMAGE_MODEL", "gpt-image-2.6-sunburst")
SIZE = os.environ.get("OPENAI_IMAGE_SIZE", "1024x1536")

SUITS = {
    "S": ("spades", "a snowy alpine ski hut at night, deep blue and silver tones"),
    "H": ("hearts", "a cozy Christmas market with mulled wine and fairy lights, warm red tones"),
    "D": ("diamonds", "a glamorous casino with gold coins and jewels, gold and amber tones"),
    "C": ("clubs", "an autumn forest and hunting lodge, rich green and brown tones"),
}
RANKS = {
    1: "as a legendary hero in a grand, majestic heroic pose",
    2: "relaxed, raising a mug in a toast",
    3: "laughing with a big grin",
    4: "giving a thumbs up and winking",
    5: "dancing happily",
    6: "as a chef with a tall hat",
    7: "as a lucky gambler holding a fan of cards",
    8: "as a rock star with a guitar",
    9: "as an adventurous explorer with a map",
    10: "as a superhero with a flowing cape",
    11: "as a medieval jack/knave (squire) in renaissance costume",
    12: "as a queen-card style royal court figure with an elegant crown and gown, humorous drag style",
    13: "as a king with a crown, royal robe and scepter",
}

BASE = ("Use the man from the photo as the only character and keep his face clearly recognizable "
        "(same face, hair, moustache and beard). Create a vertical playing card illustration "
        "in a polished, colorful cartoon style for the {suit} suit, {rank}. Setting: {theme}. "
        "Subtly include {suit} symbols in the scene. Full-bleed artwork, no card border, "
        "no letters, no numbers, no text.")


def jobs():
    for s, (suit, theme) in SUITS.items():
        for r, rank in RANKS.items():
            yield s + str(r), BASE.format(suit=suit, rank=rank, theme=theme)
    yield "JB", ("Use the man from the photo as the only character and keep his face clearly "
                 "recognizable. Vertical playing card illustration of him as a mischievous court "
                 "jester (Joker) in black and silver motley with bells, polished cartoon style, "
                 "full-bleed artwork, no letters, no numbers, no text.")
    yield "JR", ("Use the man from the photo as the only character and keep his face clearly "
                 "recognizable. Vertical playing card illustration of him as a cheerful court "
                 "jester (Joker) in red and gold motley juggling cards, polished cartoon style, "
                 "full-bleed artwork, no letters, no numbers, no text.")
    yield "back", ("Design the back of a playing card: a symmetric ornamental pattern in deep "
                   "blue and gold with a small round cartoon portrait medallion of the man from "
                   "the photo in the center, keep his face recognizable, no text.")


def edit(photo, prompt):
    cmd = ["curl", "-sS", "--fail-with-body", "https://api.openai.com/v1/images/edits",
           "-H", "Authorization: Bearer " + os.environ["OPENAI_API_KEY"],
           "-F", "image=@" + photo, "--form-string", "model=" + MODEL,
           "--form-string", "size=" + SIZE, "--form-string", "prompt=" + prompt]
    res = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
    if res.returncode != 0:
        raise RuntimeError(res.stdout[:500] + res.stderr[:500])
    return base64.b64decode(json.loads(res.stdout)["data"][0]["b64_json"])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("photo")
    ap.add_argument("--only")
    ap.add_argument("--force", action="store_true")
    ap.add_argument("--workers", type=int, default=4)
    a = ap.parse_args()
    os.makedirs(OUT_DIR, exist_ok=True)

    # Send a reasonably sized, correctly oriented PNG to the API.
    src = ImageOps.exif_transpose(Image.open(a.photo)).convert("RGB")
    src.thumbnail((1536, 1536))
    tmp = tempfile.NamedTemporaryFile(suffix=".png", delete=False)
    src.save(tmp.name)

    only = set(a.only.split(",")) if a.only else None
    todo = [(i, p) for i, p in jobs() if (only is None or i in only)
            and (a.force or not os.path.exists(os.path.join(OUT_DIR, i + ".jpg")))]
    print(f"{len(todo)} images to generate with {MODEL}")

    def run(job):
        cid, prompt = job
        for attempt in range(3):
            try:
                img = Image.open(io.BytesIO(edit(tmp.name, prompt))).convert("RGB")
                img.thumbnail((512, 768))
                img.save(os.path.join(OUT_DIR, cid + ".jpg"), quality=85)
                print("ok", cid, flush=True)
                return True
            except Exception as e:  # noqa: BLE001
                print("fail", cid, attempt + 1, e, file=sys.stderr, flush=True)
        return False

    with ThreadPoolExecutor(a.workers) as ex:
        results = list(ex.map(run, todo))
    failed = [j[0] for j, ok in zip(todo, results) if not ok]
    print("failed:", ",".join(failed) if failed else "none")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
