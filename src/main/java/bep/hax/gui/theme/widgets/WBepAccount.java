package bep.hax.gui.theme.widgets;

import bep.hax.gui.theme.BepWidget;
import meteordevelopment.meteorclient.gui.WidgetScreen;
import meteordevelopment.meteorclient.gui.widgets.WAccount;
import meteordevelopment.meteorclient.systems.accounts.Account;
import meteordevelopment.meteorclient.utils.render.color.Color;

public class WBepAccount extends WAccount implements BepWidget {
    public WBepAccount(WidgetScreen screen, Account<?> account) {
        super(screen, account);
    }

    protected Color loggedInColor() {
        return this.tones().loggedIn;
    }

    protected Color accountTypeColor() {
        return this.tones().textDim;
    }
}
