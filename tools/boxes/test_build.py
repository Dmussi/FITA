import io
from build import read

XML = """<LaunchBox>
<Game><Name>Orbit: Wars</Name><DatabaseID>1</DatabaseID><Platform>Nintendo Game Boy</Platform></Game>
<Game><Name>Elsewhere</Name><DatabaseID>2</DatabaseID><Platform>Some Computer</Platform></Game>
<Game><Name>No Pictures</Name><DatabaseID>3</DatabaseID><Platform>Nintendo Game Boy</Platform></Game>
<GameAlternateName><AlternateName>Orbit | Senki</AlternateName><DatabaseID>1</DatabaseID><Region>Japan</Region></GameAlternateName>
<GameImage><DatabaseID>1</DatabaseID><FileName>fan.png</FileName><Type>Fanart - Box - Front</Type></GameImage>
<GameImage><DatabaseID>1</DatabaseID><FileName>scan.jpg</FileName><Type>Box - Front</Type><Region>North America</Region></GameImage>
<GameImage><DatabaseID>1</DatabaseID><FileName>jp.jpg</FileName><Type>Box - Front</Type><Region>Japan</Region></GameImage>
<GameImage><DatabaseID>1</DatabaseID><FileName>back.jpg</FileName><Type>Box - Back</Type><Region>Germany</Region></GameImage>
<GameImage><DatabaseID>1</DatabaseID><FileName>../no.jpg</FileName><Type>Box - Spine</Type></GameImage>
<GameImage><DatabaseID>1</DatabaseID><FileName>shot.jpg</FileName><Type>Screenshot - Gameplay</Type></GameImage>
</LaunchBox>"""
out = read(io.BytesIO(XML.encode()))
assert out["gb"] == ["Orbit: Wars|Orbit Senki\tu:scan.jpg j:jp.jpg\te:back.jpg\t"], out["gb"]
assert not out["snes"]
print("The lists are right")
