"""Generates artwork for every card from one or more photos via the OpenAI image edit API.

Usage:
    OPENAI_API_KEY=... python3 tools/generate_card_art.py PHOTO [PHOTO ...] [--only H12,JR] [--force]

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

CAST = ("Use the three men from the reference photos as the only main characters and keep each "
        "face clearly recognizable: (1) the man with short reddish-blond hair, moustache and goatee; "
        "(2) the man with a very long brown beard, ponytail and backwards black cap; "
        "(3) the man with short brown hair and thin metal glasses. ")
RULES = (" It is a funny evening among best friends who adore each other: exaggerated, humorous, "
         "over-the-top affection (bear hugs, cuddling, big smacking kisses on cheeks and foreheads, "
         "playful smooches, carrying each other), comedic facial expressions. Fully clothed and "
         "nothing sexual. One single scene (not a collage or comic panels). Vertical full-bleed playing card artwork, no border, "
         "no letters, no numbers, no text.")

# One completely different scene and art style per card.
SCENES = {
    "S1": "epic fantasy oil painting: the three as knights on a mountain peak in a triumphant group hug, sunrise behind them",
    "S2": "1950s black-and-white film noir: under one umbrella in the rain, two plant dramatic kisses on the cheeks of the third, who blushes",
    "S3": "Japanese ukiyo-e woodblock print: three samurai bowing and then hugging under a giant wave",
    "S4": "pixel art 16-bit video game: the three as heroes celebrating a level-up with a group hug",
    "S5": "astronaut photo-illustration: floating in a space station, holding hands in a zero-gravity circle",
    "S6": "art nouveau poster like Alphonse Mucha: the three in flowing robes leaning on each other with flowers",
    "S7": "claymation stop-motion look: building a snowman together and hugging it and each other",
    "S8": "Wild West sepia: three cowboys on a fence, arms around each other's shoulders at sunset",
    "S9": "deep sea diving illustration: in diving suits underwater giving each other a bubbly group hug among fish",
    "S10": "Renaissance fresco: the three as cherub-surrounded philosophers embracing in a painted dome",
    "S11": "cyberpunk neon city at night: matching LED jackets, fist bump turning into a hug",
    "S12": "Bollywood movie poster: dancing together in colorful costumes, one lifts another in joy",
    "S13": "Gothic cathedral stained glass window: the three as kings with joined hands",
    "H1": "Pixar-like 3D animation: a giant red heart-shaped hot air balloon, the three hugging in the basket",
    "H2": "watercolor: cozy sofa under one big blanket, sharing popcorn and leaning on each other",
    "H3": "Valentine's greeting card vintage style: the three holding one huge heart, lipstick kiss marks all over their cheeks",
    "H4": "Studio Ghibli-inspired painting: lying in a flower meadow, heads together, looking at clouds",
    "H5": "wedding-photo parody: the three in tuxedos, one carried bride-style by the other two who kiss his forehead",
    "H6": "baroque oil painting: a heart-shaped cake, one feeding cake to another while the third kisses the cake-smeared cheek",
    "H7": "1980s aerobics VHS look: neon headbands, group hug at the end of a workout",
    "H8": "children's crayon drawing style: three stick-figure-like but recognizable friends holding hands under a rainbow",
    "H9": "romantic Paris street painting: in front of the Eiffel Tower with heart balloons, a cheesy kiss on the cheek, the third pretending to faint",
    "H10": "comic book pop art like Roy Lichtenstein: dramatic tearful reunion hug with a huge smooch and ben-day dots, no speech bubbles",
    "H11": "medieval tapestry: three squires sharing a cloak around a fire, heads on each other's shoulders",
    "H12": "rococo painting: on a garden swing together, blowing kisses, surrounded by roses and doves",
    "H13": "Christmas market at night, cinematic: three kings under mistletoe in a huge bear hug, puckered lips, smacking cheek kisses, mulled wine",
    "D1": "Art Deco gold poster: the three on top of a skyscraper, champagne toast and shoulder hug",
    "D2": "Las Vegas casino, glossy: winning the jackpot together and jumping into a hug",
    "D3": "Egyptian papyrus painting style: three pharaohs side by side, holding hands",
    "D4": "steampunk illustration: in an airship cockpit, goggles on, a celebratory group hug",
    "D5": "disco 1970s: under a glitter ball, disco dip with a theatrical kiss on the cheek",
    "D6": "Hollywood red carpet photo-illustration: two kiss the third on both cheeks at once while paparazzi flash",
    "D7": "pirate adventure painting: on a treasure chest full of diamonds, the three hugging in victory",
    "D8": "K-pop boy band album cover: matching sparkly outfits, finger hearts and a group hug",
    "D9": "Indiana-style jungle temple adventure: one pulls the others up a cliff, then a relieved hug",
    "D10": "superhero team splash page: three caped heroes landing together, arms around each other",
    "D11": "Venetian carnival painting: masks lifted, sharing a gondola and leaning together",
    "D12": "Versailles ballroom painting: waltzing together in a trio, laughing",
    "D13": "Imperial Russian Faberge style: three tsars on one throne, squeezed together in a hug",
    "C1": "Viking saga illustration: three Vikings on a longship bow, arms locked, shouting with joy",
    "C2": "cozy autumn watercolor: raking leaves and jumping into the leaf pile together",
    "C3": "Oktoberfest beer tent, painterly: clinking beer steins, one kisses the long beard of the other, everyone laughing",
    "C4": "camping by a campfire, warm illustration: one sleeping bag shared like a burrito, goodnight forehead kisses, all three laughing",
    "C5": "Irish pub folk art: dancing a jig together with arms on shoulders",
    "C6": "Bob Ross-like landscape painting: the three hugging in front of happy little trees",
    "C7": "golf course caricature: celebrating a hole in one, two kissing the golf trophy and the third",
    "C8": "Robin Hood in Sherwood forest storybook: merry men in green, arms around each other",
    "C9": "hobbit-like cozy round-door cottage fantasy art: second breakfast, one hugs the other two",
    "C10": "football (soccer) stadium sports photo-illustration: scoring a goal, three-man pile hug with a sweaty victory kiss on the head",
    "C11": "Alpine yodel postcard 1960s: lederhosen, on a mountain meadow, arms around each other",
    "C12": "fairytale ball illustration: crowned queens' court in a playful trio dance, humorous",
    "C13": "Scottish highland painting: three clan kings in kilts, giant group hug on a castle wall",
    "JB": "surreal Salvador Dali-like painting: three jesters in black and silver, melting clocks, juggling and hugging",
    "JR": "circus poster: three jesters in red and gold forming a human pyramid that ends in a hug",
    "back": "symmetric ornamental card back in deep blue and gold with a small round medallion in the center showing the three friends' faces cheek to cheek",
}


def jobs():
    for cid, scene in SCENES.items():
        yield cid, CAST + "Scene: " + scene + "." + RULES


def edit(photos, prompt):
    cmd = ["curl", "-sS", "--fail-with-body", "https://api.openai.com/v1/images/edits",
           "-H", "Authorization: Bearer " + os.environ["OPENAI_API_KEY"]]
    for p in photos:
        cmd += ["-F", "image[]=@" + p]
    cmd += ["--form-string", "model=" + MODEL,
           "--form-string", "size=" + SIZE, "--form-string", "prompt=" + prompt]
    res = subprocess.run(cmd, capture_output=True, text=True, timeout=600)
    if res.returncode != 0:
        raise RuntimeError(res.stdout[:500] + res.stderr[:500])
    return base64.b64decode(json.loads(res.stdout)["data"][0]["b64_json"])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("photos", nargs="+")
    ap.add_argument("--only")
    ap.add_argument("--force", action="store_true")
    ap.add_argument("--workers", type=int, default=4)
    a = ap.parse_args()
    os.makedirs(OUT_DIR, exist_ok=True)

    # Send a reasonably sized, correctly oriented PNG to the API.
    tmps = []
    for photo in a.photos:
        src = ImageOps.exif_transpose(Image.open(photo)).convert("RGB")
        src.thumbnail((1024, 1024))
        tmp = tempfile.NamedTemporaryFile(suffix=".png", delete=False)
        src.save(tmp.name)
        tmps.append(tmp.name)

    only = set(a.only.split(",")) if a.only else None
    todo = [(i, p) for i, p in jobs() if (only is None or i in only)
            and (a.force or not os.path.exists(os.path.join(OUT_DIR, i + ".jpg")))]
    print(f"{len(todo)} images to generate with {MODEL}")

    def run(job):
        cid, prompt = job
        for attempt in range(3):
            try:
                img = Image.open(io.BytesIO(edit(tmps, prompt))).convert("RGB")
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
