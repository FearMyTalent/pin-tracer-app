"""Zet fouten en een overzicht van alle schermafbeeldingen (JPEG in base64) in het log van GitHub Actions."""
import base64, glob, io, os, re
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw

for path in glob.glob("wear/build/outputs/androidTest-results/**/*.xml", recursive=True):
    for case in ET.parse(path).iter("testcase"):
        fault = case.find("failure")
        print("TEST", case.get("name"), case.get("time"), "MISLUKT" if fault is not None else "geslaagd")
        if fault is not None:
            print("\n".join((fault.text or "").splitlines()[:25]))

for path in glob.glob("wear/build/outputs/connected_android_test_additional_output/**/*.txt", recursive=True):
    print("TEST", os.path.basename(path), open(path).read())

shots = glob.glob("wear/build/outputs/connected_android_test_additional_output/**/*.png", recursive=True)
shots = sorted((s for s in shots if re.match(r"\d", os.path.basename(s))), key=lambda s: int(re.match(r"\d+", os.path.basename(s))[0]))
if shots:
    size, columns = 340, 5
    sheet = Image.new("RGB", (size * columns, size * -(-len(shots) // columns)), "white")
    mask = Image.new("L", (size - 6, size - 6))
    ImageDraw.Draw(mask).ellipse((0, 0, size - 7, size - 7), fill=255)
    for index, shot in enumerate(shots):
        print("SCHERM", os.path.basename(shot))
        image = Image.open(shot).convert("RGB").resize(mask.size)
        sheet.paste(image, (index % columns * size, index // columns * size), mask)
    data = io.BytesIO()
    sheet.save(data, "JPEG", quality=80)
    text = base64.b64encode(data.getvalue()).decode()
    print("\n".join("BEELD " + text[i:i + 1000] for i in range(0, len(text), 1000)))
