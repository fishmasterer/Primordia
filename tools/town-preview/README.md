# Town preview

Draws rival cities (whole, wrecked, half rebuilt), town houses and ward buildings from their plans, without the game.
A block is drawn from its own model and textures; light, particles and block entities (beds, banners) are not.

    ./gradlew townPreview -q > /tmp/blocks.txt
    python3 tools/town-preview/render.py OUT /tmp/blocks.txt build/moddev/artifacts/neoforge-*-client-extra-aka-minecraft-resources.jar src/main/resources/assets [filter]
