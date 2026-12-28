# Create: Apparel

Create: Apparel is a modern fashion addon for Create, bringing automated clothing production and customizable outfits to Minecraft.

- Turn fibers into thread, weave and dye fabrics, and sew clothes using Create-powered machines.
- Mix and match clothing, shoes, and accessories in your Wardrobe, with colors, patterns, silhouettes, and layering options.
- Display your outfits with mannequins, hangers, clothing racks, and mirrors.
- Bring your town to life with Citizen NPCs, clothing shops, fashion photography, and advertisements.

## Minecraft 1.21.1 / NeoForge / 0.2.0

Use Java 21, NeoForge 21.1.265 and Create 6.0.x starting at 6.0.10 (tested with 6.0.10-280). Install the same Apparel version on the server and all clients.

- While wearing garments, use the buttons beside the armor slots in your inventory to show or hide each piece. Hidden armor stays equipped. The client setting `armorVisibilityToggle.enabled` controls these buttons.
- PlayerAnimator 2.0.4 and Player Animation Library 1.1.7 are optional. Apparel follows the final body and limb poses. In PAL first-person mode, sleeves follow the visible arms. A bend affects clothing when the player mesh also bends. You can use either library independently. With both libraries and Custom Player Animations 5.9.10 active, both local and remote players can stay in their idle poses during the Emotecraft clap. Clothing follows the final player pose. To use the clap in this configuration, disable Custom Player Animations.
- With an Iris shader pack active, mirrors use the static surface. Turn shaders off to restore live reflections. You can leave Sodium and Iris installed.
- The NeoForge Create: Destroy fork 0.4.4 adds synthetic materials. Create: Aeronautics 1.3.2 with Sable 2.0.6 provides moving structures. Use the Minecraft 1.21.1 versions of these optional mods and their dependencies.

## Upgrading to 0.2.0

**Back up your world before opening it.** This update removes Cash Registers placed in the world, held by players or stored in inventories. They have no replacement drop and do not convert to Stock Tickers. Linked storage and its contents stay in place. Ordinary racks and mannequins keep their real clothes. Old shop links and pending purchases expire. Existing districts start at iron with zero sales. Eligible residents receive their first daily income once.

## Running a shop

- Connect a Create Stock Ticker to your stock network and seat a Stock Keeper beside it. As a network administrator, use a single empty rack or mannequin on the ticker. Select one of each garment to display. Place the registered display to initialize its prices. Breaking the display clears prices. Craft the item alone to clear its registration.
- Use a rack to add an item to a Create Shopping List. Sneak with an empty hand to open the rack controls. Use a mannequin to browse individual garments. Hand the list to the Stock Keeper to pay. Items on a Table Cloth can share the same list within the same shop.
- Craft a Packager or Re-Packager with paper. Use a Smart Phone on the resulting Bagger or Re-Bagger to choose a size, color and rare bag setting. The last machine to pack an order determines its wrapping.
- Citizen purchases and player payments in the configured currency count towards the district containing the checkout ticker. The default currency is emeralds. With Create: Numismatics installed, the economy uses Spurs and the six coin denominations.
