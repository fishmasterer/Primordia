Pixel art for the 0.17 goods (Gift Bundle, Barter Stump, Feast Cake, Feeding Trough, Scent Post, Call Horn,
Hide Drum, Species Banner). `kit.py` holds the colour ramps shared with the rest of the mod's art.

    python3 icons.py <out-dir>                 # item icons (copy the ones you want into textures/item)
    python3 blocks.py  src/main/resources/assets/primordia/textures/block   # Barter Stump, Feast Cake
    python3 blocks2.py src/main/resources/assets/primordia/textures/block   # Feeding Trough, Scent Post
    python3 blocks3.py src/main/resources/assets/primordia/textures/block   # Species Banner (greyscale, tinted)

Each script imports `kit` from its own folder.

`spices.py` draws the seven star-trade spices and the creature egg (shell and tinted spot layer):

    python3 spices.py src/main/resources/assets/primordia/textures/item

`voyage_items.py` draws the Outpost Kit (a strapped steel crate with a marker flag).
