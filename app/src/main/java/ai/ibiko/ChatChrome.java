package ai.ibiko;

import ai.ibiko.stage.StageView;

/** The chat header, the drawer rows and the composer. The activity only opens them. */
final class ChatChrome {
    private final MainActivity a;

    ChatChrome(MainActivity a) {
        this.a = a;
    }

    void bindHeader() {

        android.view.View ivie = a.findViewById(R.id.tabIvie);
        android.view.View obi = a.findViewById(R.id.tabObi);
        android.view.View ibiko = a.findViewById(R.id.tabIbiko);
        if (ivie != null)
            ivie.setOnClickListener(v -> a.selectPersona("ivie"));
        if (obi != null)
            obi.setOnClickListener(v -> a.selectPersona("obi"));
        if (ibiko != null)
            ibiko.setOnClickListener(v -> a.selectPersona("ibiko", true));

        android.view.View menu = a.findViewById(R.id.btnMenu);
        if (menu != null)
            menu.setOnClickListener(v -> a.toggleDrawer());

        android.view.View fresh = a.findViewById(R.id.btnNewChat);
        if (fresh != null)
            fresh.setOnClickListener(v -> a.startNewChatSafely());
        android.view.View drawerNew = a.findViewById(R.id.btnDrawerNew);
        if (drawerNew != null)
            drawerNew.setOnClickListener(v -> a.startNewChatSafely());
        android.view.View workload = a.findViewById(R.id.workload);
        if (workload != null)
            workload.setOnClickListener(v -> {
                if (a.model != null) {
                    ai.ibiko.chat.ui.WorkloadSheet.show(a, a.model, a.brainLabel(), a.ibikoOwn()); // the context window, the agents at work, today
                }
            });
        android.view.View projects = a.findViewById(R.id.btnDrawerProjects);
        if (projects != null)
            projects.setOnClickListener(v -> {
                if (a.chatPane != null) {
                    a.chatPane.openProjects();
                }
            });
        android.view.View workspaceRow = a.findViewById(R.id.btnDrawerWorkspace);
        if (workspaceRow != null)
            workspaceRow.setOnClickListener(v -> {
                a.closeDrawer();
                a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.WorkspaceActivity.class));
            });
        android.view.View noticesRow = a.findViewById(R.id.btnNotices);
        if (noticesRow != null)
            noticesRow.setOnClickListener(v -> {
                a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.NotificationsActivity.class));
            });
        android.view.View socialRow = a.findViewById(R.id.btnDrawerSocial);
        if (socialRow != null)
            socialRow.setOnClickListener(v -> {
                a.closeDrawer();
                // the social media manager: the campaigns, each opening its studio (accounts are a tap away there)
                a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.CampaignsActivity.class));
            });
        android.view.View providers = a.findViewById(R.id.btnProviders);
        if (providers != null)
            providers.setOnClickListener(v -> {
                a.closeDrawer();
                a.openProviders();
            });
        android.view.View ibikoMode = a.findViewById(R.id.ibikoMode);
        if (ibikoMode != null)
            ibikoMode.setOnClickListener(v -> a.chooseIbikoMode());
        android.view.View connectors = a.findViewById(R.id.btnConnectors);
        if (connectors != null)
            connectors.setOnClickListener(v -> {
                a.closeDrawer();
                a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.ConnectorsActivity.class));
            });
        android.view.View settings = a.findViewById(R.id.btnTheme);
        if (settings != null)
            settings.setOnClickListener(v -> {
                a.closeDrawer();
                a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.SettingsActivity.class));
            });
        android.view.View usage = a.findViewById(R.id.btnUsage);
        if (usage != null)
            usage.setOnClickListener(v -> {
                a.closeDrawer();
                a.startActivity(new android.content.Intent(a, ai.ibiko.chat.ui.UsageActivity.class));
            });
        android.view.View header = a.findViewById(R.id.tv_header_sub);
        if (header != null)
            header.setOnClickListener(v -> a.modelMenu.showModelSwitch());
        android.view.View manage = a.findViewById(R.id.btnManageChats);
        if (manage != null)
            manage.setOnClickListener(v -> a.openHistory());
        android.view.View scrim = a.findViewById(R.id.drawerScrim);
        if (scrim != null)
            scrim.setOnClickListener(v -> a.closeDrawer());
        // the app opens on an empty chat with Obi (the chats so far are in the menu), not on the last conversation
        if (a.chats != null) {
            a.chats.fresh(StageView.OBI);
        }
        a.setThink(0, false); // the chat the app opens on is a new section, so thinking starts at Ordinary
        a.selectPersona(StageView.OBI);
        a.bindComposer();
        a.refreshSend();
        a.crash.bind();
        }

    private android.widget.ListPopupWindow slashMenu;

    /** Typing "/" in the box: the prompts Ibiko can run, narrowed by what follows the slash (SlashPrompts). */
    private void slash(final android.widget.EditText field, CharSequence typed) {
        final java.util.List<ai.ibiko.chat.SlashPrompts.Entry> found = ai.ibiko.chat.SlashPrompts.match(typed);
        if (found.isEmpty()) {
            if (slashMenu != null) {
                slashMenu.dismiss();
            }
            Object kept = field.getTag(R.id.et_message);
            if (kept instanceof String && (typed == null || typed.length() == 0)) {
                field.setTag(R.id.et_message, null);
                field.setText((String) kept); // the "/" cleared: the words typed before it come back
                field.setSelection(field.length());
            }
            return;
        }
        if (slashMenu == null) {
            slashMenu = new android.widget.ListPopupWindow(a);
            slashMenu.setAnchorView(field);
            slashMenu.setModal(false); // the keyboard stays, so the pilot can keep narrowing the list
            slashMenu.setInputMethodMode(android.widget.PopupWindow.INPUT_METHOD_NEEDED);
            // a rounded card, as the app's dialogs: 20dp corners, a fine outline, a shadow, a little in from the edges
            float d = a.getResources().getDisplayMetrics().density;
            android.graphics.drawable.GradientDrawable card = new android.graphics.drawable.GradientDrawable();
            card.setColor(a.getColor(R.color.bg_surface));
            card.setCornerRadius(20 * d);
            card.setStroke((int) Math.max(1, d), a.getColor(R.color.line));
            slashMenu.setBackgroundDrawable(card);
            slashMenu.setHorizontalOffset((int) (12 * d));
            slashMenu.setVerticalOffset((int) (-8 * d));
        }
        final float dp = a.getResources().getDisplayMetrics().density;
        android.view.View anchor = slashMenu.getAnchorView();
        if (anchor != null && anchor.getWidth() > 0) {
            slashMenu.setWidth(anchor.getWidth() - (int) (24 * dp));
        }
        slashMenu.setAdapter(new android.widget.BaseAdapter() {
            @Override
            public int getCount() {
                return found.size();
            }

            @Override
            public Object getItem(int i) {
                return found.get(i);
            }

            @Override
            public long getItemId(int i) {
                return i;
            }

            @Override
            public android.view.View getView(int i, android.view.View old, android.view.ViewGroup parent) {
                ai.ibiko.chat.SlashPrompts.Entry e = found.get(i);
                android.widget.LinearLayout row = new android.widget.LinearLayout(a);
                row.setOrientation(android.widget.LinearLayout.VERTICAL);
                row.setPadding((int) (16 * dp), (int) (10 * dp), (int) (16 * dp), (int) (10 * dp));
                android.widget.TextView name = new android.widget.TextView(a);
                name.setText(e.name);
                name.setTextSize(15);
                name.setTextColor(a.getColor(R.color.text_primary));
                android.widget.TextView what = new android.widget.TextView(a);
                what.setText(e.group + " \u00B7 " + (e.screen != null ? "opens the screen" : e.prompt.trim() + (e.needsMore() ? " \u2026" : "")));
                what.setTextSize(12);
                what.setTextColor(a.getColor(R.color.text_secondary));
                what.setSingleLine(true);
                what.setEllipsize(android.text.TextUtils.TruncateAt.END);
                row.addView(name);
                row.addView(what);
                return row;
            }
        });
        slashMenu.setHeight((int) (Math.min(found.size(), 6) * 58 * dp));
        slashMenu.setOnItemClickListener((parent, view, i, id) -> {
            ai.ibiko.chat.SlashPrompts.Entry e = found.get(i);
            slashMenu.dismiss();
            Object kept = field.getTag(R.id.et_message);
            field.setTag(R.id.et_message, null);
            String before = kept instanceof String ? (String) kept : "";
            if (e.screen != null) {
                field.setText("");
                openScreen(e.screen);
            } else if (e.needsMore()) {
                field.setText(e.prompt + before); // the words typed before the "/" finish the prompt
                field.setSelection(field.length()); // the pilot finishes it: what for, what of
            } else {
                field.setText(e.prompt);
                a.sendComposer();
            }
        });
        a.handler.post(() -> {
            if (!a.isFinishing() && field.getWindowToken() != null) {
                slashMenu.show();
                android.widget.ListView rows = slashMenu.getListView();
                if (rows != null) {
                    // the rows' press highlight keeps inside the rounded corners
                    rows.setClipToOutline(true);
                    rows.setOutlineProvider(new android.view.ViewOutlineProvider() {
                        @Override
                        public void getOutline(android.view.View v, android.graphics.Outline o) {
                            o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 20 * dp);
                        }
                    });
                    rows.setDivider(null);
                    rows.setVerticalScrollBarEnabled(false);
                }
            }
        });
    }

    private void openScreen(String screen) {
        android.content.Intent i;
        switch (screen) {
            case ai.ibiko.chat.SlashPrompts.TODAY:
                i = new android.content.Intent(a, ai.ibiko.chat.ui.TodayActivity.class);
                break;
            case ai.ibiko.chat.SlashPrompts.LEADS:
                i = ai.ibiko.chat.ui.SocialActivity.leads(a, null);
                break;
            case ai.ibiko.chat.SlashPrompts.CAMPAIGNS:
                i = new android.content.Intent(a, ai.ibiko.chat.ui.CampaignsActivity.class);
                break;
            case ai.ibiko.chat.SlashPrompts.PRODUCTS:
                i = new android.content.Intent(a, ai.ibiko.chat.ui.CatalogActivity.class);
                break;
            default:
                i = new android.content.Intent(a, ai.ibiko.chat.ui.SocialActivity.class);
        }
        a.startActivity(i);
    }

    void bindComposer() {

        android.widget.EditText field = a.findViewById(R.id.et_message);
        if (field != null) {
            field.setOnFocusChangeListener((v, focused) -> {
                if (focused && a.drawerOpen()) {
                    a.closeDrawer(); // typing: the drawer folds away, the keyboard has the screen
                }
            });
            field.addTextChangedListener(new android.text.TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (!a.dictating() && count > 0 && a.attachments != null
                            && ai.ibiko.chat.Attachments.longPaste(s.subSequence(start, start + count), ai.ibiko.chat.Tuning.PASTE_CHARS.get(a.prefs))) {
                        // a long paste becomes an attachment, as in Claude, instead of filling the box
                        final String pasted = s.subSequence(start, start + count).toString();
                        final int from = start, to = start + count;
                        a.handler.post(() -> {
                            android.text.Editable e = field.getText();
                            if (e != null && to <= e.length()) {
                                e.delete(from, to);
                            }
                            a.attachments.add(new ai.ibiko.chat.ui.ComposerAttachments.Item("text", "Pasted text", null, pasted));
                        });
                    }
                    a.refreshSend();
                    slash(field, s);
                }

                @Override
                public void afterTextChanged(android.text.Editable s) {
                }
            });
        }
        android.widget.HorizontalScrollView attachScroll = a.findViewById(R.id.attach_scroll);
        android.widget.LinearLayout attachRow = a.findViewById(R.id.attach_row);
        if (attachScroll != null && attachRow != null) {
            a.attachments = new ai.ibiko.chat.ui.ComposerAttachments(a, attachScroll, attachRow, a::refreshSend);
        }
        android.view.View send = a.findViewById(R.id.btn_send);
        android.view.View voice = a.findViewById(R.id.btn_voice);
        a.bindQuickRow();
        a.bindThink(); // Tools lives in the chip row now: one tools button, not two
        if (field != null) {
            field.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEND) {
                    a.sendComposer();
                    return true;
                }
                return false;
            });
        }
        if (send != null) {
            send.setOnClickListener(v -> a.sendComposer());
        }
        if (voice != null) {
            voice.setOnClickListener(v -> a.toggleDictation());
            voice.setOnLongClickListener(v -> {
                if (a.assistant == null) {
                    a.note("Command mode is not ready yet.");
                    return true;
                }
                a.commandSession = a.assistant.commandGateway().beginVoiceCommandMode();
                a.note("Command mode is on for the next message. It can pause, resume or cancel one task.");
                return true;
            });
        }

        a.wireStarter(R.id.chip_explain, "Explain this in plain words");
        a.wireStarter(R.id.chip_draw, "Draw me a bicycle");
        a.wireStarter(R.id.chip_crash, "What can you do from this chat?");
        }
}
