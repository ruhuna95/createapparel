package com.rexhub.createapparel.guide;

public final class RetailGuide {
    public static final String ID = "retail";
    private static final String[][] TEXT = {
            {"Connect a stocked warehouse and Packager to a Stock Ticker.", "在庫のある倉庫と梱包機をストックティッカーに接続します。"},
            {"Place a Seat beside the ticker, level with it or one block below.", "ストックティッカーの隣の同じ高さか1段下にシートを置きます。"},
            {"Seat a Stock Keeper beside exactly one ticker.", "倉庫番を座らせます。隣り合うストックティッカーは1台だけにします。"},
            {"Use a rack or mannequin on the ticker to register goods.", "ストックティッカーにラックやマネキンを使い、販売する衣服を登録します。"},
            {"Select displayed goods and give the Shopping List to the keeper.", "展示品を選び、買い物リストを倉庫番に渡します。"},
            {"Collect your package near the ticker.", "ストックティッカーの近くで荷物を受け取ります。"}
    };

    private RetailGuide() { }
    public static String title(boolean japanese) { return japanese ? "衣服店の開き方" : "Setting up an apparel shop"; }
    public static int textCount() { return TEXT.length; }
    public static String text(int index, boolean japanese) { return TEXT[index][japanese ? 1 : 0]; }

    public static final String[][] PACKING = {
            {"Attach a Bagger to the inventory holding your goods.", "品物を入れたチェストに袋詰め機を取り付けます。"},
            {"A redstone pulse packs the goods. Bag size and color start out random.", "レッドストーン信号で袋詰めします。初めはサイズと色がランダムです。"},
            {"Right-click with a Smart Phone to choose the size, color and rare design.", "スマートフォンで右クリックして、サイズ・色・レア柄を選びます。"},
            {"The next bag uses the new settings. A named rare design has its own size and color.", "次の紙袋から設定が反映されます。レア柄を指定するとサイズと色も決まります。"},
            {"Move the bag like any other package. A standard Packager can unpack it.", "小包と同じように運び、通常の梱包機で開封できます。"}
    };

    public static final String[][] REPACKING = {
            {"Collect the packages from a split order in one inventory.", "分割された注文の荷物を同じ保管庫に集めます。"},
            {"Attach a Re-Bagger and supply redstone power.", "再袋詰め機を取り付け、レッドストーン信号を送ります。"},
            {"Use a Smart Phone to choose the new bag here, independently of the first Bagger.", "再袋詰め後の紙袋の外見は、この機械にスマートフォンで設定します。"},
            {"Once all parts arrive, the Re-Bagger combines the order in a new bag.", "分割された荷物が揃うと、新しい紙袋にまとめて送り出します。"},
            {"An unsplit package passes through without changing its appearance.", "分割されていない荷物は、見た目を変えずにそのまま通ります。"}
    };
}
