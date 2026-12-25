package com.rexhub.createapparel.data.client;

import com.rexhub.createapparel.commerce.ShoppingBags;
import java.util.function.BiConsumer;

public final class FashionLanguage {
    private FashionLanguage() { }
    public static void guides(BiConsumer<String, String> consumer, boolean japanese) {
        String[][] guides = {
                {"camera", "Creates reusable advertising photos of Citizens and players.", "市民やプレイヤーの広告写真を撮影する。", "Photograph a model", "モデルを撮影", "Use on a Citizen to choose clothes and pay its quoted emerald fee. Use in the air for a free self-portrait. Other players must approve.", "市民に使用して衣装を選び、表示されたエメラルドを支払う。空中使用なら自分を無料撮影。他プレイヤーは本人の承認が必要。"},
                {"photo", "Edit this photo for use in ads. Outfits and poses stay as captured, while player skins stay up to date.", "広告の元になる写真。衣服と体の向きは撮影時に固定され、スキンは現在のものが映る。", "Edit and reuse", "編集と再利用", "Use to edit framing, colors and alignment. Craft one photo alone into two identical copies. Print unprinted posters or billboard panels with a Deployer holding the photo. Printing does not consume the photo.", "使用すると背景・範囲・位置寄せを編集。単体クラフトで同じ写真2枚に複製する。写真を持たせたデプロイヤーで未印刷ポスター・看板パネルに印刷する。印刷では写真を消費しない。"},
                {"advertisement", "Displays a local photo or a shared signage channel as one connected rectangular advertisement.", "パネルをつなげて長方形の広告を作り、写真や配信中の映像を表示する。", "Place and configure", "設置と設定", "Poster: one block wide, two blocks tall, hung on a wall like a painting. Add blank billboard or signage panels to complete a rectangle. Removed billboard panels are blank until the final panel is collected. Sneak-place for an independent group. Link a shop with the Smart Phone.", "ポスターは横1×縦2マスで、絵画のように壁へ設置する。白紙の看板やサイネージを長方形に並べてつなげる。看板の回収品は最後の1枚だけ写真入りになる。スニーク設置は独立。スマートフォンで購入先をリンクする。"},
                {"broadcaster", "Updates one signage channel across every dimension of this world.", "ワールド全ディメンションの同じサイネージチャンネルを一括更新する。", "Publish", "配信", "Set a channel and place up to nine photos into the grid. Close the menu to publish a fading scene loop. Empty signage loops three built-in photos. Stored photos are returned when the broadcaster breaks; published scenes remain.", "チャンネルを設定して3×3枠へ最大9枚の写真を入れ、画面を閉じるとフェード切替で繰り返し配信する。未設定のサイネージは同梱の3枚を繰り返す。配信機を壊すと保管写真は返却され、配信済みシーンは残る。"}
        };
        for (var row : guides) {
            String base = "guide.createapparel." + row[0];
            consumer.accept(base + ".tooltip.summary", row[japanese ? 2 : 1]);
            consumer.accept(base + ".tooltip.condition1", row[japanese ? 4 : 3]);
            consumer.accept(base + ".tooltip.behaviour1", row[japanese ? 6 : 5]);
        }
        consumer.accept("guide.createapparel.photo.tooltip.short_summary",
                japanese ? "編集できる写真データ。" : "Editable photo data.");
        for (var row : new String[][]{
                {"poster", "A poster for fashion advertisements.", "ファッション広告のポスター。"},
                {"billboard_panel", "A billboard panel for fashion advertisements.", "ファッション広告の看板パネル。"},
                {"signage_panel", "Digital signage for fashion advertisements.", "ファッション広告のデジタルサイネージ。"}
        }) {
            consumer.accept("block.createapparel." + row[0] + ".tooltip.summary", row[japanese ? 2 : 1]);
        }
    }
    public static void add(BiConsumer<String, String> consumer, boolean japanese) {
        consumer.accept("block.createapparel.bagger", japanese ? "袋詰め機" : "Bagger");
        consumer.accept("block.createapparel.re_bagger", japanese ? "再袋詰め機" : "Re-Bagger");
        consumer.accept("guide.createapparel.bagger.tooltip.summary", japanese ? "アイテムを紙袋に梱包。スマートフォンで紙袋の外見を設定。" : "Packs goods into shopping bags. Use a Smart Phone to customize the paper bag.");
        consumer.accept("guide.createapparel.re_bagger.tooltip.summary", japanese ? "分割された注文を一つの紙袋にまとめる。スマートフォンで紙袋の外見を設定。" : "Combines a split order into one shopping bag. Use a Smart Phone to customize the paper bag.");
        consumer.accept("guide.createapparel.bag.tooltip.summary", japanese ? "小包と同じように配送・開封できる。" : "Ship and open like a regular package.");
        for (int i = 0; i < ShoppingBags.ITEMS.size(); i++) {
            var id = ShoppingBags.ITEMS.get(i).getId().getPath();
            consumer.accept("item.createapparel." + id, japanese ? "ショッピングバッグ" : "Shopping Bag");
        }
        String[][] entries = {
                {"screen.createapparel.bag_size", "Size: %s", "サイズ：%s"},
                {"screen.createapparel.bag_color", "Color: %s", "色：%s"},
                {"screen.createapparel.rare", "Rare: %s", "レア：%s"},
                {"screen.createapparel.bag_random", "Random", "ランダム"},
                {"screen.createapparel.bag_fixed", "Fixed", "固定"},
                {"screen.createapparel.bag_by_design", "Preset", "柄で固定"},
                {"screen.createapparel.bag_design_hint", "This design sets the bag’s size and color.", "この柄はサイズと色が決まっています。"},
                {"screen.createapparel.bag_rare_hint", "Ordinary bags occasionally come with a rare design.", "通常の紙袋に、まれにレア柄が混ざります。"},
                {"screen.createapparel.bag_none", "None", "無し"},
                {"screen.createapparel.small", "Small", "小"},
                {"screen.createapparel.medium", "Medium", "中"},
                {"screen.createapparel.tall", "Tall", "縦長"},
                {"screen.createapparel.large", "Large", "大"},
                {"message.createapparel.shop.invalid", "Hold one empty, unregistered rack or mannequin.", "未登録の空のラックかマネキンを1台だけ手に持ってください。"},
                {"message.createapparel.shop.rack", "Choose one garment that fits this rack.", "このラックに掛けられる衣服を1点選んでください。"},
                {"message.createapparel.shop.mannequin", "Choose one garment per available slot on this mannequin.", "このマネキンに着せられる衣服を各部位に1点ずつ選んでください。"},
                {"message.createapparel.shop.denied", "You cannot manage this shop.", "この店を管理する権限がありません。"},
                {"message.createapparel.shop.ticker", "Check the connection to the Stock Ticker.", "ストックティッカーとの接続を確認してください。"},
                {"message.createapparel.shop.stale", "The display or price has changed. Check your Shopping List.", "展示品か価格が変わりました。買い物リストを確認してください。"},
                {"message.createapparel.shop.limit", "Your order is too large. Reduce the quantity or check out first.", "注文の上限に達しました。数量を減らすか、先にお会計をしてください。"},
                {"screen.createapparel.shop", "Mannequin", "マネキン"},
                {"screen.createapparel.pose", "Change pose", "ポーズ変更"},
                {"screen.createapparel.buy", "Left click to add one, right click to remove one", "左クリックで1点追加、右クリックで1点減らす"},
                {"screen.createapparel.price", "1–9 to set payment from hotbar, scroll to adjust", "1～9で支払品を指定、スクロールで数量変更"},
                {"message.createapparel.shop.linked", "Linked to the display", "販売設備とリンクしました"},
                {"message.createapparel.shop.unlinked", "Unlinked from the display", "販売設備とのリンクを解除しました"},
                {"block.createapparel.poster", "Fashion Poster", "ファッションポスター"},
                {"block.createapparel.billboard_panel", "Billboard Panel", "広告看板パネル"},
                {"block.createapparel.signage_panel", "Digital Signage Panel", "サイネージパネル"},
                {"block.createapparel.signage_broadcaster", "Signage Broadcaster", "サイネージ配信機"},
                {"item.createapparel.camera", "Camera", "カメラ"},
                {"item.createapparel.advertising_photo", "Advertising Photo", "広告写真"},
                {"jei.createapparel.photo_copy.input", "Use one captured photo. Player crafting only.", "撮影済みの写真1枚を使用。プレイヤーのクラフトのみ対応。"},
                {"jei.createapparel.photo_copy.output", "Both copies retain all original photo data.", "写真データが完全に同じ写真2枚になります。"},
                {"screen.createapparel.fashion.lock", "Outfit lock", "服装ロック"},
                {"message.createapparel.photo.failed", "Photography failed: check the quote, emeralds, inventory space and model distance", "撮影できません。見積り、エメラルド、空きスロット、モデルとの距離を確認してください"},
                {"screen.createapparel.photo.capture", "Model photography", "モデル撮影"},
                {"screen.createapparel.photo.return_clothes", "Clothing is returned when you close this menu.", "※メニューを閉じたら衣服は返却されます"},
                {"screen.createapparel.photo.edit", "Edit advertising photo", "広告写真を編集"},
                {"screen.createapparel.photo.consent", "Photography request", "撮影の承認"},
                {"screen.createapparel.photo.consent_hint", "A nearby player wants to photograph you. Your outfit and pose are captured; your player skin stays current.", "近くのプレイヤーから撮影依頼が届きました。衣服とポーズは撮影時に固定され、スキンは現在のものを参照します。"},
                {"screen.createapparel.photo.background", "Background: %s", "背景: %s"},
                {"screen.createapparel.photo.framing", "Framing: %s", "範囲: %s"},
                {"screen.createapparel.photo.aspect", "Fit: %s", "表示: %s"},
                {"screen.createapparel.photo.horizontal", "Horizontal: %s", "横寄せ: %s"},
                {"screen.createapparel.photo.vertical", "Vertical: %s", "縦寄せ: %s"},
                {"screen.createapparel.photo.mirror", "Mirror: %s", "左右反転: %s"},
                {"screen.createapparel.photo.pose", "Pose: %s", "ポーズ: %s"},
                {"screen.createapparel.photo.body_yaw", "Body direction: %s", "身体の向き: %s"},
                {"screen.createapparel.photo.save", "Save", "保存"},
                {"screen.createapparel.photo.approve", "Approve", "承認"},
                {"screen.createapparel.photo.value.full_body", "Full body", "全身"},
                {"screen.createapparel.photo.value.upper_body", "Upper body", "上半身"},
                {"screen.createapparel.photo.value.close_up", "Close-up", "顔"},
                {"screen.createapparel.photo.value.fit", "Fit", "全体を収める"},
                {"screen.createapparel.photo.value.fill", "Fill", "面を満たす"},
                {"screen.createapparel.photo.value.left", "Left", "左"},
                {"screen.createapparel.photo.value.center", "Center", "中央"},
                {"screen.createapparel.photo.value.right", "Right", "右"},
                {"screen.createapparel.photo.value.up", "Top", "上"},
                {"screen.createapparel.photo.value.down", "Bottom", "下"},
                {"screen.createapparel.advertisement.control", "Advertisement settings", "広告の設定"},
                {"screen.createapparel.advertisement.channel", "Channel (a-z, 0-9, _)", "チャンネル（英小文字・数字・_）"},
                {"screen.createapparel.advertisement.scene", "Scene: %s / %s", "シーン: %s / %s"},
                {"message.createapparel.advertisement.channel_denied", "You cannot update this channel.", "このチャンネルを更新する権限がありません。"}
        };
        for (var entry : entries) consumer.accept(entry[0], entry[japanese ? 2 : 1]);
        String[] en = {"Cool", "Cute", "Simple", "Flashy", "Casual", "Formal", "Feminine", "Masculine", "Kids", "Thin", "Thick"};
        String[] ja = {"かっこいい", "かわいい", "シンプル", "派手", "ラフ", "フォーマル", "女性服", "男性服", "子供服", "薄着", "厚着"};
        for (var tag : com.rexhub.createapparel.fashion.FashionTag.values()) consumer.accept("fashion_tag.createapparel." + tag.id(), (japanese ? ja : en)[tag.ordinal()]);
    }
}
