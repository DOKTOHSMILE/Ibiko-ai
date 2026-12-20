package ai.ibiko.social;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Posts on the pilot's own account, from inside Ibiko, after their yes: the network's page is opened with the account
 * they signed in to (Social accounts), the words are typed into its composer and its own Post button is pressed, as
 * they would. It says "posted" only when the network shows it went (the composer closed, or its "sent" notice); if
 * anything is not where it should be, nothing is guessed: the post is handed to the app instead, for the pilot to
 * press Post. Facebook and X; the others take a photo, a community or a chat first, so they keep the hand-off.
 * Within the account's posting limits ({@link SocialLimits.Kind#POST}).
 */
public final class SocialPoster {
    private SocialPoster() {
    }

    /** How long a post may take, from opening the page to the network confirming it. */
    static final long POST_MS = 60_000;
    /** The slowest upload a video is given time for (bytes a second): a weak mobile line. */
    static final long SLOW_LINE = 24 * 1024;
    /** The most time a video upload gets, however big. */
    static final long MOST_UPLOAD_MS = 15 * 60_000L;

    /**
     * How long one go at the page may take: a minute for words and pictures; a video gets the time to upload it on a
     * slow line on top (its size at {@link #SLOW_LINE}), at most {@link #MOST_UPLOAD_MS}. The page waits while the
     * network's Post button stays greyed out for the upload, so a big video on slow data isn't given up on too soon.
     */
    static long budget(long bytes, boolean video) {
        return video ? POST_MS + Math.min(MOST_UPLOAD_MS, Math.max(0, bytes) * 1000 / SLOW_LINE) : POST_MS;
    }
    static final long TICK_MS = 1_500;

    /** What happened. */
    public static final class Result {
        public final boolean posted;
        public final String said;
        /** The post's own link when the network showed it (X's "View" after sending), else "". */
        public final String url;
        /** True only when the network itself showed the post went out; Post pressed alone is not proof. */
        public final boolean confirmed;

        Result(boolean posted, String said) {
            this(posted, said, "", false);
        }

        Result(boolean posted, String said, String url, boolean confirmed) {
            this.posted = posted;
            this.said = said;
            this.url = url == null ? "" : url;
            this.confirmed = confirmed;
        }

        /** Nothing was posted, and why. */
        public static Result failed(String said) {
            return new Result(false, said);
        }
    }

    /** The network for an app name ("facebook", "x"), when Ibiko can post there itself; null otherwise. */
    public static Platform direct(String app) {
        if ("facebook".equals(app)) {
            return Platform.FACEBOOK;
        }
        if ("x".equals(app) || "twitter".equals(app)) {
            return Platform.X;
        }
        return null;
    }

    /** True when Ibiko can post on this network now: a signed-in account in use and the network switched on. */
    public static boolean ready(Context c, Platform p) {
        if (p == null) {
            return false;
        }
        if (!c.getSharedPreferences("ibiko", Context.MODE_PRIVATE).getBoolean("social_direct", true)) {
            return false; // the pilot chose to press Post themselves
        }
        SocialAccounts all = SocialWeb.accounts(c);
        SocialAccounts.Account a = all.inUse(p);
        return a != null && all.on(p, true);
    }

    /** Where the composer is: X opens it with the words already in; Instagram's is its own site; Facebook's is its feed. */
    static String composeUrl(Platform p, String text) {
        if (p == Platform.X) {
            return "https://x.com/intent/post?text=" + android.net.Uri.encode(text);
        }
        if (p == Platform.INSTAGRAM) {
            return "https://www.instagram.com/";
        }
        return "https://m.facebook.com/";
    }

    /** As {@link #script(String, String, java.util.List, boolean)}: a new post, no tags. */
    static String script(String net, String text) {
        return script(net, text, null, false);
    }

    /**
     * The steps on the page, run every {@link #TICK_MS}: open the composer (or the comment box), type the words, tag
     * each named person (typed as @Name, then the network's first suggestion picked), press the network's own Post
     * (or Comment, Reply) button once, then watch for the box to clear or the "sent" notice. Returns the stage.
     */
    static String script(String net, String text, java.util.List<String> tags, boolean comment) {
        return script(net, text, tags, comment, false);
    }

    /**
     * As above; with {@code image}, the picture (already on the page as {@code window.__dvimg}, base64 JPEG) is put in the
     * composer's own file field before Post is pressed, and Post waits for its preview. "noimage" when it can't be
     * attached: nothing is posted without it.
     */
    static String script(String net, String text, java.util.List<String> tags, boolean comment, boolean image) {
        StringBuilder t = new StringBuilder("[");
        if (tags != null) {
            for (int i = 0; i < tags.size(); i++) {
                t.append(i == 0 ? "" : ",").append(quote(tags.get(i)));
            }
        }
        t.append(']');
        return "(function(net,text,tags,comment,image){var d=window.__dv||(window.__dv={stage:0,ti:0,typed:false,tries:0,missed:[]});"
                + "function vis(e){return e&&e.getBoundingClientRect&&e.getBoundingClientRect().height>0;}"
                // the composer (and its Photos row) can sit in a shadow root; a query on the document misses it
                + "function all(sel){var out=[],seen=[];function walk(root){if(!root||seen.indexOf(root)>=0)return;seen.push(root);"
                + "try{var a=root.querySelectorAll(sel);for(var i=0;i<a.length;i++)out.push(a[i]);"
                + "var n=root.querySelectorAll('*');for(var j=0;j<n.length;j++)if(n[j].shadowRoot)walk(n[j].shadowRoot);}catch(e){}}"
                + "walk(document);return out;}"
                + "function q(s){var a=all(s);for(var i=0;i<a.length;i++)if(vis(a[i]))return a[i];return null;}"
                // last match in a set wins: the open composer is after the feed. divs are included because Facebook's
                // "Photos" row is a div, not a button
                + "function byText(re){var sets=['[role=button],button,a','[aria-label]','div,span,li'];var best=null,bestTop=-1e9;"
                + "for(var s=0;s<sets.length;s++){var a=all(sets[s]);"
                + "for(var i=0;i<a.length;i++){var raw=(a[i].getAttribute('aria-label')||a[i].innerText||'').replace(/\\s+/g,' ').trim();"
                + "if(!raw||raw.length>=80||!re.test(raw)||!vis(a[i]))continue;var top=a[i].getBoundingClientRect().top;"
                + "if(top>=bestTop){best=a[i];bestTop=top;}}}return best;}"
                + "function row(el){var e=el;for(var n=0;n<4&&e&&e.parentElement;n++){var p=e.parentElement;"
                + "var role=p.getAttribute&&(p.getAttribute('role')||'');"
                + "if(role=='button'||p.tagName=='BUTTON'||p.tagName=='A')return p;"
                + "var pt=(p.innerText||'').replace(/\\s+/g,' ').trim();var et=(e.innerText||'').replace(/\\s+/g,' ').trim();"
                + "if(pt.length>et.length+16)break;e=p;}return e;}"
                // a real finger, not a script click: Facebook ignores a click that isn't one, so the picture chooser never opens
                + "function point(el){if(!el||!el.getBoundingClientRect)return '';var r=el.getBoundingClientRect();"
                + "if(r.width<2||r.height<2)return '';return Math.round(r.left+r.width/2)+','+Math.round(r.top+Math.min(22,r.height/2));}"
                + "function photoRow(){return byText(/^(photos?|photo\\/?videos?|photos?\\/videos?|add photos?(?:\\/videos?)?|add photo\\/video|media)$/i);}"
                + "function box(){var b=d.box;if(b&&b.isConnected&&vis(b)){if(!head||has(b)||!anyHas())return b;d.box=null;}"
                + "b=q('[data-testid=tweetTextarea_0]')"
                + "||(comment?(q('[aria-label*=omment][contenteditable=true]')||q('textarea[name=comment_text]')||q('textarea[aria-label*=omment]')):null)"
                + "||q('div[contenteditable=true][role=textbox]')||q('[contenteditable=true][aria-label*=\"mind\" i]')"
                + "||q('textarea[aria-label*=\"mind\" i],textarea[placeholder*=\"mind\" i]')||q('[data-lexical-editor]')"
                + "||q('textarea[name=xc_message]')||q('div[contenteditable=true]')||q('textarea');"
                + "if(!b){var nodes=all('[contenteditable=true],textarea,[role=textbox]');"
                + "for(var i=0;i<nodes.length;i++){var lab=(nodes[i].getAttribute('aria-label')||nodes[i].getAttribute('placeholder')||'');"
                + "if(/what.?s on your mind|write something|create a post/i.test(lab)){b=nodes[i];break;}}}"
                + "if(b)d.box=b;return b;}"
                + "function said(b){return b?((b.tagName=='TEXTAREA'?b.value:b.innerText)||'').trim():'';}"
                // compared without spacing, case or punctuation: the composer may change line breaks, quotes or emoji
                + "function norm(x){return (x||'').toLowerCase().replace(/[^a-z0-9]+/g,'');}"
                + "var head=norm(text).substring(0,24);"
                + "function has(b){return !head||norm(said(b)).indexOf(head)>=0;}"
                // the words anywhere in the composer: Facebook redraws it after a picture or a link preview, and the box
                // found then can be another (a caption field) while the words sit in the first one
                + "function anyHas(){if(!head)return true;var a=all('[contenteditable=true],textarea,[role=textbox]');"
                + "for(var i=0;i<a.length;i++)if(vis(a[i])&&has(a[i]))return true;return false;}"
                // puts the words in (a tag adds to them); in an editor box tried three ways, stopping as soon as the words show:
                // typing at the caret, a paste (Facebook's editor takes this when it ignores typing), an input event
                + "function put(b,s,add){b.focus();if(b.tagName=='TEXTAREA'){var set=Object.getOwnPropertyDescriptor(HTMLTextAreaElement.prototype,'value').set;"
                + "set.call(b,add?(b.value||'')+s:s);b.dispatchEvent(new Event('input',{bubbles:true}));return;}"
                + "var sel=window.getSelection();var r=document.createRange();r.selectNodeContents(b);if(add)r.collapse(false);"
                + "sel.removeAllRanges();sel.addRange(r);"
                + "var want=norm(s).substring(0,24),ok=function(){return norm(said(b)).indexOf(want)>=0;};"
                // with line breaks a paste goes first: typing drops them in Facebook's editor ("pay.I help")
                + "var paste=function(){try{var dt=new DataTransfer();dt.setData('text/plain',s);"
                + "b.dispatchEvent(new ClipboardEvent('paste',{clipboardData:dt,bubbles:true,cancelable:true}));}catch(e){}};"
                // ONE way per call: Facebook's editor takes a paste or typing a moment later, so the words weren't there
                // yet when looked for at once, the next way went in too, and a post carried its words four times. The
                // next tick looks (anyHas) before trying the next way; the whole box is selected, so a retry replaces
                + "if(ok())return;var k=d.pm||0;d.pm=k+1;"
                + "var how=add?'exec':(s.indexOf('\\n')>=0?['paste','exec','input','set']:['exec','paste','input','set'])[Math.min(k,3)];"
                + "if(how=='paste')paste();"
                + "else if(how=='exec'){try{document.execCommand('insertText',false,s);}catch(e){}}"
                + "else if(how=='input'){try{b.dispatchEvent(new InputEvent('beforeinput',{inputType:'insertText',data:s,bubbles:true,cancelable:true}));}catch(e){}}"
                + "else if(said(b)==''){b.innerText=s;b.dispatchEvent(new InputEvent('input',{inputType:'insertText',data:s,bubbles:true}));}}"
                + "function u8(b64){var bin=atob(b64||'');if(!bin.length)return null;"
                + "if(Uint8Array.from)return Uint8Array.from(bin,function(ch){return ch.charCodeAt(0);});"
                + "var arr=new Uint8Array(bin.length);for(var k=0;k<bin.length;k++)arr[k]=bin.charCodeAt(k);return arr;}"
                + "if(/login|checkpoint/.test(location.href))return 'signedout';"
                // the picture's preview in the composer: a blob or data image (or a background drawn from one), its Remove
                // or Delete button, or the "Add more photos" row Facebook shows only once a picture is in
                + "function pic(){if(all('[data-testid=attachments] img,[data-testid=attachments] video,img[src^=\\\"blob:\\\"],video[src^=\\\"blob:\\\"],"
                + "img[src^=\\\"data:image\\\"],[aria-label*=emove][role=button],[aria-label*=elete][role=button],[aria-label*=emove photo],[aria-label*=elete photo]').length>0)return true;"
                + "var bg=all('[style*=\\\"blob:\\\"],[style*=\\\"data:image\\\"]');if(bg.length>0)return true;"
                + "return !!byText(/^add more photos?(\\/videos?)?$/i);}"
                + "if(d.stage==0){var b=box();"
                + "if(!b&&net=='facebook'&&!comment){var o=byText(/what.?s on your mind|write something/i);if(o){o.click();return 'opening';}}"
                + "if(!b&&net=='instagram'&&!comment){if(image&&d.img!==2)return att();"
                + "if(d.img==2){var nx=byText(/^next$/i);if(nx){var nxy=point(row(nx));if(nxy)return 'tap:'+nxy;row(nx).click();return 'opening';}}"
                + "var cr=byText(/^(new post|create|select from computer)$/i);if(cr){var cxy=point(row(cr));if(cxy)return 'tap:'+cxy;row(cr).click();return 'opening';}}"
                + "if(!b&&comment){var c=byText(/^(comment|write a comment.*|reply)$/i);if(c){c.click();return 'opening';}}"
                + "if(!b)return 'waiting';if(image&&!comment&&d.img!==2)return att();if(!anyHas())put(b,text,false);"
                // the words not in yet (the composer still loading): typed again on the next tick, a few times
                + "if(!anyHas()&&(d.t0=(d.t0||0)+1)<4)return 'typing';d.stage=1;return 'typed';}"
                + "if(d.stage==1){if(d.ti>=tags.length){d.stage=2;return 'tagsdone';}var b1=box();if(!b1)return 'nottyped';"
                + "if(!d.typed){put(b1,' @'+tags[d.ti],true);d.typed=true;d.tries=0;return 'tagging';}"
                + "var opt=q('[data-testid=typeaheadResult]')||q('[role=listbox] [role=option]')||q('li[role=option]')||q('[role=option]');"
                + "if(opt){opt.click();d.ti++;d.typed=false;return 'tagged';}"
                + "if(++d.tries>4){d.missed.push(tags[d.ti]);d.ti++;d.typed=false;return 'notag';}return 'tagwait';}"
                // the picture goes in first, the words after it: Facebook redraws the composer when a picture is
                // added, and words typed before can be lost or doubled
                + "function att(){"
                + "if(!d.img){var vid=/^video/.test(window.__dvtype||'');"
                + "var sel=vid?'input[type=file][accept*=video]':'input[type=file][accept*=image]';"
                + "var found=all(sel);if(!found.length)found=all('input[type=file]');var inp=found.length?found[0]:null;"
                + "if(!inp&&net=='facebook'){var ph=photoRow();"
                + "if(ph&&(d.opened||0)<4){d.opened=(d.opened||0)+1;var xy=point(row(ph));if(xy)return 'tap:'+xy;row(ph).click();return 'imgopen';}}"
                + "if(!inp&&net=='instagram'){var ig=byText(/^(select from computer|new post|create)$/i);"
                + "if(ig&&(d.opened||0)<6){d.opened=(d.opened||0)+1;var ixy=point(row(ig));if(ixy)return 'tap:'+ixy;row(ig).click();return 'imgopen';}}"
                + "if(!inp){d.it=(d.it||0)+1;return d.it>12?'noimage':'imgwait';}"
                // every picture of the post at once (window.__dvimgs), else the one picture: one file field takes them all
                + "try{var L=window.__dvimgs||[{d:window.__dvimg,t:window.__dvtype,n:window.__dvname}];var dt=new DataTransfer();"
                + "for(var j=0;j<L.length;j++){var arr=u8(L[j].d);if(!arr)return 'noimage';"
                + "dt.items.add(new File([arr],L[j].n||('post'+j+'.jpg'),{type:L[j].t||'image/jpeg'}));}"
                + "if(L.length>1)inp.multiple=true;"
                + "var tracker=inp._valueTracker;if(tracker)tracker.setValue('');"
                + "inp.files=dt.files;inp.dispatchEvent(new Event('input',{bubbles:true}));inp.dispatchEvent(new Event('change',{bubbles:true}));"
                + "d.img=1;d.field=inp;return 'imgset';}catch(e){d.field=null;}"
                + "var phE=photoRow();if(phE&&(d.opened||0)<4){d.opened=(d.opened||0)+1;var xyE=point(row(phE));if(xyE)return 'tap:'+xyE;}"
                + "return 'noimage';}"
                + "if(pic()){d.img=2;return 'imgready';}"
                // the file was set but Facebook drew no preview yet: the words can still go in. If the field stayed
                // empty, one click asks the phone's file chooser, which this app answers with the picture
                + "if(d.field&&d.field.files&&d.field.files.length&&(d.pt||0)>3){d.img=2;return 'imgready';}"
                + "if(!d.picked){d.picked=1;var ph2=photoRow();var xy2=ph2?point(row(ph2)):'';if(xy2)return 'tap:'+xy2;"
                + "try{if(d.field)d.field.click();}catch(e){}return 'imgopen';}"
                + "d.pt=(d.pt||0)+1;return d.pt>14?'noimage':'imgload';}"
                + "if(d.stage==2&&image&&d.img!==2)return att();"
                // the box can be redrawn empty (Facebook does, after a picture is added): the words go in again, never doubled
                + "if(d.stage==2){var b2=box();"
                + "if(net=='instagram'&&!b2){var nx2=byText(/^next$/i);if(nx2){var nxy2=point(row(nx2));if(nxy2)return 'tap:'+nxy2;row(nx2).click();return 'opening';}return 'waiting';}"
                + "if(b2&&!anyHas()){if((d.rt=(d.rt||0)+1)<=4){put(b2,text,false);return 'retyped';}return 'nottyped';}"
                // mbasic is a real form: the file set above goes out with the words, with no React composer in the way
                + "var classic=q('textarea[name=xc_message]');"
                + "if(classic&&classic.form&&(!image||(d.field&&d.field.files&&d.field.files.length))){if(!has(classic))put(classic,text,false);"
                + "classic.form.submit();d.stage=3;return 'clicked';}"
                // the wide blue Post, not the grey one in the header (that one stays disabled until the words are in)
                + "function press(){var re=comment?/^(comment|post|reply|send)$/i:(net=='instagram'?/^(share)$/i:/^(post|share now|publish)$/i);"
                + "var nodes=all('[role=button],button,a,div,span'),grey=null,best=null;"
                + "for(var i=0;i<nodes.length;i++){var raw=(nodes[i].getAttribute('aria-label')||nodes[i].innerText||'').replace(/\\s+/g,' ').trim();"
                + "if(!raw||raw.length>20||!re.test(raw)||!vis(nodes[i]))continue;"
                + "var off=nodes[i].getAttribute('aria-disabled')=='true'||nodes[i].disabled;"
                + "if(off){if(!grey)grey=nodes[i];}"
                + "else if(!best||nodes[i].getBoundingClientRect().width>best.getBoundingClientRect().width)best=nodes[i];}"
                + "return best||grey||byText(re);}"
                + "var btn=q('[data-testid=tweetButton]')||q('[data-testid=tweetButtonInline]')||press();"
                // the picture must still be there when Post is pressed (a redraw can drop it): a few looks, then another way in
                + "if(image&&!pic()){d.gone=(d.gone||0)+1;return d.gone>6?'noimage':'imgcheck';}"
                + "if(!btn)return 'nobutton';if(btn.getAttribute('aria-disabled')=='true'||btn.disabled)return 'disabled';"
                // the keyboard down first: it moves the page as it closes, so Post is found again once it has gone
                + "var ae=document.activeElement;if(ae&&ae!==document.body&&!d.kb){d.kb=1;try{ae.blur();}catch(e){}return 'kbdown';}"
                // a real finger on Post (Facebook's composer can ignore a script click), then the click as well
                + "var xyP=point(btn);d.stage=3;d.btn=btn;if(xyP)return 'press:'+xyP;btn.click();return 'clicked';}"
                + "if(d.stage==3){var b3=box();var body=document.body?document.body.innerText:'';"
                // proof only: X's toast with the new post's link, or the network's own words that it went out.
                // The composer closing or emptying is not proof (a redraw, a discard or an error page does that too)
                + "var sl=q('[data-testid=toast] a[href*=\\\"/status/\\\"]')||q('[role=alert] a[href*=\\\"/status/\\\"]');"
                + "if(sl){d.url=sl.href;return 'done';}"
                + "if(/your post was sent|your post is now (?:published|live|up)|your reply was sent|your post has been shared/i.test(body))return 'done';"
                + "if(!b3||said(b3)==''){d.g=(d.g||0)+1;return d.g>=4?'gone':'checking';}"
                // still there after the finger: one script click on the same Post
                + "d.ck=(d.ck||0)+1;if(d.ck==3&&d.btn&&vis(d.btn)&&d.btn.getAttribute('aria-disabled')!='true'){d.btn.click();return 'clicked';}"
                + "return 'checking';}"
                + "return 'waiting';})(" + quote(net) + "," + quote(text) + "," + t + "," + comment + "," + image + ")";
    }

    /** A JavaScript string literal of {@code s}: quotes, backslashes, line ends and other control characters escaped. */
    static String quote(String s) {
        String t = s == null ? "" : s;
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == '"' || c == '\\') {
                b.append('\\').append(c);
            } else if (c == '\n') {
                b.append("\\n");
            } else if (c == '\r') {
                b.append("\\r");
            } else if (c < 0x20 || c == 0x2028 || c == 0x2029 || c == '<') {
                b.append(String.format(java.util.Locale.ROOT, "\\u%04x", (int) c)); // "<" too: no </script> tricks
            } else {
                b.append(c);
            }
        }
        return b.append('"').toString();
    }

    /** Posts {@code text} on {@code p} with the account in use. Call it off the main thread. */
    public static Result post(Context c, Platform p, String text) {
        return post(c, p, text, null, null);
    }

    /**
     * Posts {@code text} on {@code p} with the account in use, tagging {@code tags}; with {@code commentOn} (a post's
     * link) it is a comment under that post instead. Call it off the main thread.
     */
    public static Result post(Context c, Platform p, String text, java.util.List<String> tags, String commentOn) {
        return post(c, p, text, tags, commentOn, (java.io.File) null);
    }

    /** How long to wait for a dropped connection before trying the page again. */
    static final long OFFLINE_WAIT_MS = 15_000;

    /** The most a picture may be to go with a post: it travels to the page as text. */
    static final long MOST_IMAGE = 8L * 1024 * 1024;
    /** The largest video posted through the page (it goes in as text first); a bigger one is shared instead. */
    static final long MOST_VIDEO = 25L * 1024 * 1024;

    /** A post's file is a video, by its name. */
    public static boolean isVideo(java.io.File f) {
        return f != null && f.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(mp4|m4v|mov|webm|3gp|mkv)$");
    }

    /** The file's media type, by its name: what the network's page is told it is. */
    public static String mime(java.io.File f) {
        switch (extension(f)) {
            case "png": return "image/png";
            case "gif": return "image/gif";
            case "webp": return "image/webp";
            case "mp4": case "m4v": return "video/mp4";
            case "mov": return "video/quicktime";
            case "webm": return "video/webm";
            case "3gp": return "video/3gpp";
            case "mkv": return "video/x-matroska";
            default: return "image/jpeg";
        }
    }

    static String extension(java.io.File f) {
        String n = f == null ? "" : f.getName().toLowerCase(java.util.Locale.ROOT);
        int dot = n.lastIndexOf('.');
        return dot < 0 ? "jpg" : n.substring(dot + 1);
    }

    /**
     * As above, with {@code image} (a JPEG) attached to a new post. The picture goes into the composer's own file field
     * and Post waits for its preview; when it can't be attached nothing is posted (a campaign post never goes out
     * without its picture), and the result says so.
     */
    public static Result post(Context c, Platform p, String text, java.util.List<String> tags, String commentOn, java.io.File image) {
        return post(c, p, text, tags, commentOn, image == null ? java.util.Collections.<java.io.File>emptyList()
                : java.util.Collections.singletonList(image));
    }

    /** The most pictures one post can carry on a network (X takes four; Facebook more, kept to ten). */
    public static int mostPictures(Platform p) {
        return p == Platform.X ? 4 : 10;
    }

    /**
     * As above, with several pictures (the post's own and the ones the person added), all attached at once; a video
     * goes alone. Pictures past the network's limit are left out.
     */
    public static Result post(Context c, Platform p, String text, java.util.List<String> tags, String commentOn,
            java.util.List<java.io.File> images) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw new IllegalStateException("posting waits for the page: call it off the main thread");
        }
        synchronized (SocialWeb.SWITCH) { // never while a campaign has another account in use
            return postNow(c, p, text, tags, commentOn, images);
        }
    }

    private static Result postNow(Context c, Platform p, String text, java.util.List<String> tags, String commentOn,
            java.util.List<java.io.File> images) {
        java.util.List<java.io.File> pics = new java.util.ArrayList<java.io.File>();
        for (java.io.File f : images) {
            if (f != null) {
                pics.add(f);
            }
        }
        if (!pics.isEmpty() && isVideo(pics.get(0))) {
            pics = pics.subList(0, 1); // a video is posted on its own
        } else {
            pics.removeIf(SocialPoster::isVideo); // pictures together; a video among them can't join
            if (pics.size() > mostPictures(p)) {
                pics = new java.util.ArrayList<java.io.File>(pics.subList(0, mostPictures(p)));
            }
        }
        java.io.File image = pics.isEmpty() ? null : pics.get(0);
        if (text == null || text.trim().isEmpty()) {
            return new Result(false, "There was nothing to post.");
        }
        SocialAccounts all = SocialWeb.accounts(c);
        SocialAccounts.Account a = all.inUse(p);
        if (a == null) {
            return new Result(false, "No " + p.shown + " account is signed in here (menu › Social accounts).");
        }
        SocialLimits lim = SocialWeb.limits(c);
        final boolean comment = commentOn != null && !commentOn.isEmpty();
        final SocialLimits.Kind kind = comment ? SocialLimits.Kind.COMMENT : SocialLimits.Kind.POST;
        SocialLimits.Verdict v = lim.check(a.id, p, kind, System.currentTimeMillis());
        if (!v.ok) {
            return new Result(false, "Not posted: " + v.why);
        }
        final String net = p == Platform.X ? "x" : p == Platform.INSTAGRAM ? "instagram" : "facebook";
        String data = null;
        if (image != null && !comment) {
            boolean video = isVideo(image);
            if (!image.isFile() || image.length() > (video ? MOST_VIDEO : MOST_IMAGE)) {
                return new Result(false, !image.isFile() ? "The picture for this post isn't there."
                        : "The video is too big to post from here (over " + MOST_VIDEO / (1024 * 1024) + " MB): share it from the post's menu instead.");
            }
            try {
                data = android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(image.toPath()), android.util.Base64.NO_WRAP);
            } catch (java.io.IOException e) {
                return new Result(false, "The picture for this post couldn't be read.");
            }
        }
        final boolean withImage = data != null;
        final String js = script(net, text.trim(), tags, comment, withImage);
        String extra = "";
        if (withImage && pics.size() > 1) {
            StringBuilder list = new StringBuilder("window.__dvimgs=[");
            for (int i = 0; i < pics.size(); i++) {
                java.io.File f = pics.get(i);
                if (!f.isFile() || f.length() > MOST_IMAGE) {
                    return new Result(false, "One of the pictures for this post isn't there or is too big.");
                }
                try {
                    String d = i == 0 ? data : android.util.Base64.encodeToString(java.nio.file.Files.readAllBytes(f.toPath()),
                            android.util.Base64.NO_WRAP);
                    list.append(i == 0 ? "" : ",").append("{d:").append(quote(d)).append(",t:").append(quote(mime(f)))
                            .append(",n:").append(quote("post" + i + "." + extension(f))).append("}");
                } catch (java.io.IOException e) {
                    return new Result(false, "One of the pictures for this post couldn't be read.");
                }
            }
            extra = list.append("];").toString();
        }
        final String setImage = withImage ? extra + "window.__dvimg=" + quote(data) + ";window.__dvtype=" + quote(mime(image))
                + ";window.__dvname=" + quote("post." + extension(image)) + ";true" : null;
        // flexible in how it gets there, strict in what it does: when the page never got as far as pressing Post (its
        // composer, its picture field, its words), it is tried once more from another of the network's own pages.
        // Once Post has been pressed it is never pressed again, so nothing is doubled.
        if (p == Platform.FACEBOOK) {
            FacebookBasic.find(c); // the HTML-only site, when Facebook gives it to this phone (looked for once a week)
        }
        String[] pages = comment ? new String[]{commentOn} : entryPages(c, p, text.trim());
        String st = "waiting";
        boolean waited = false;
        lastSeen = "";
        postUrl = "";
        chooserFiles = pics;
        final boolean sendsVideo = withImage && isVideo(image);
        final long budget = withImage ? budget(image.length(), sendsVideo) : POST_MS;
        PostWindow.video = sendsVideo; // the posting screen says "video" and "uploading", not "picture"
        if (sendsVideo) {
            UploadMeter.start(image.length()); // the bytes the app sends, against the video's size
        }
        try {
        for (int i = 0; i < pages.length; i++) {
            st = attempt(c, p, pages[i], js, setImage, budget);
            if ("offline".equals(st) && !waited) {
                // the connection dropped before Post: wait for it to come back and try the same page once more
                waited = true;
                try {
                    Thread.sleep(OFFLINE_WAIT_MS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
                i--;
                continue;
            }
            if (!retryable(st)) {
                break;
            }
        }
        } finally {
            chooserFiles = null;
            PostWindow.video = false;
            UploadMeter.stop();
        }
        if ("done".equals(st)) {
            lim.record(a.id, kind, System.currentTimeMillis()); // a reply counts as a comment, not a post
            SocialWeb.keepLimits(c);
            ai.ibiko.act.ActionLog.add(c.getFilesDir(), "post", p.shown + " · " + a.label, "approved", "posted", text);
            return new Result(true, "Posted on " + p.shown + " from your account (" + a.label + ").", postUrl, true);
        }
        if ("clicked".equals(st) || "checking".equals(st) || "gone".equals(st)) {
            // Post was pressed but the network never showed it went: it may have; it is not said that it did.
            // It counts against the day's cap all the same, since it most likely went out
            lim.record(a.id, kind, System.currentTimeMillis());
            SocialWeb.keepLimits(c);
            ai.ibiko.act.ActionLog.add(c.getFilesDir(), "post", p.shown + " · " + a.label, "approved", "unconfirmed", text);
            return new Result(true, "I pressed Post on " + p.shown + ", but the page didn't show it went out. It isn't"
                    + " counted as posted until Ibiko sees it on your profile; it won't be posted again, so nothing is doubled.");
        }
        if ("signedout".equals(st)) {
            all.signedIn(a.id, false);
            return new Result(false, "Your " + p.shown + " account is signed out here. Sign in again under Social accounts.");
        }
        if (!lastSeen.isEmpty()) {
            ai.ibiko.act.ActionLog.add(c.getFilesDir(), "post", p.shown + " · " + a.label, "approved", "not posted (" + st + ")",
                    lastSeen);
        }
        if ("offline".equals(st)) {
            return new Result(false, "I couldn't post on " + p.shown + ": the connection dropped, twice. Check your data or"
                    + " Wi-Fi; nothing was posted.");
        }
        if ("noimage".equals(st) || "imgwait".equals(st) || "imgload".equals(st) || "imgcheck".equals(st)) {
            return new Result(false, "I couldn't attach the " + (sendsVideo ? "video" : "picture") + " on " + p.shown
                    + ", so I didn't post it.");
        }
        if (sendsVideo && "disabled".equals(st)) {
            return new Result(false, "The video didn't finish uploading to " + p.shown + ": the connection was too slow or"
                    + " stopped sending. Nothing was posted. Try again on Wi-Fi or stronger data, or share it from the post's menu.");
        }
        String why = "nobutton".equals(st) ? "its Post button wasn't on the page" : "disabled".equals(st) ? "its Post button stayed greyed out"
                : "nottyped".equals(st) || "typing".equals(st) || "retyped".equals(st) ? "the words didn't go into its composer" : "its composer didn't open";
        return new Result(false, "I couldn't post on " + p.shown + " myself: " + why + ".");
    }

    /** The pages a new post may start from: the network's composer first, another way into it second. */
    static String[] entryPages(Platform p, String text) {
        if (p == Platform.X) {
            return new String[]{composeUrl(p, text), "https://x.com/compose/post"};
        }
        if (p == Platform.INSTAGRAM) {
            return new String[]{"https://www.instagram.com/", "https://www.instagram.com/create/select/"};
        }
        return new String[]{composeUrl(p, text), "https://mbasic.facebook.com/", "https://m.facebook.com/home.php"};
    }

    /** As above, on this phone: www.facebook.com first when Facebook gives it its HTML-only site there. */
    static String[] entryPages(Context c, Platform p, String text) {
        String[] usual = entryPages(p, text);
        if (p != Platform.FACEBOOK || FacebookBasic.agent(c).isEmpty()) {
            return usual;
        }
        String[] out = new String[usual.length + 1];
        out[0] = FacebookBasic.HOME;
        System.arraycopy(usual, 0, out, 1, usual.length);
        return out;
    }

    /** A stage at which Post was never pressed: the page didn't do its part, and another start may do better. */
    public static boolean retryable(String stage) {
        return stage == null || stage.isEmpty() || "waiting".equals(stage) || "nottyped".equals(stage) || "nobutton".equals(stage)
                || "noimage".equals(stage) || "opening".equals(stage) || "typed".equals(stage) || "disabled".equals(stage)
                || "imgopen".equals(stage) || "imgready".equals(stage) || "imgset".equals(stage) || "imgcheck".equals(stage) || "offline".equals(stage)
                // still getting ready when the time ran out (the words or the picture going in): Post was never pressed
                || "typing".equals(stage) || "retyped".equals(stage) || "imgwait".equals(stage) || "imgload".equals(stage)
                || "kbdown".equals(stage);
    }

    /** How soon to look again. A step that just changed the page is checked quickly; a wait is not. */
    static long pace(String stage) {
        if ("opening".equals(stage) || "typing".equals(stage) || "retyped".equals(stage) || "typed".equals(stage)
                || "imgopen".equals(stage) || "imgset".equals(stage) || "tagged".equals(stage) || "clicked".equals(stage)
                || "tagging".equals(stage)) {
            return 400;
        }
        return TICK_MS;
    }

    /** Pictures the page's file chooser is answered with, while a post is being made. */
    static volatile java.util.List<java.io.File> chooserFiles;

    /** Copies the post's pictures into the share folder and hands the page content URIs it can read. */
    static android.net.Uri[] chooserUris(Context app) {
        java.util.List<java.io.File> files = chooserFiles;
        if (files == null || files.isEmpty()) {
            return null;
        }
        java.io.File dir = new java.io.File(app.getCacheDir(), "share");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return null;
        }
        java.util.List<android.net.Uri> uris = new java.util.ArrayList<android.net.Uri>();
        int n = 0;
        for (java.io.File f : files) {
            if (f == null || !f.isFile()) {
                continue;
            }
            String ext = extension(f);
            java.io.File to = new java.io.File(dir, "posting-" + (n++) + "." + ext);
            try {
                java.nio.file.Files.copy(f.toPath(), to.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                android.net.Uri u = androidx.core.content.FileProvider.getUriForFile(app, "ai.ibiko.files", to);
                for (String pkg : new String[]{app.getPackageName(), "com.google.android.webview", "com.android.chrome"}) {
                    try {
                        app.grantUriPermission(pkg, u, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    } catch (RuntimeException ignored) {
                        // that package isn't here; the WebView still reads it as this app
                    }
                }
                uris.add(u);
            } catch (Exception ignored) {
                // this picture can't be handed over; the script's own file field is the other way
            }
        }
        return uris.isEmpty() ? null : uris.toArray(new android.net.Uri[0]);
    }

    /** What the page showed when a post last didn't go out: its address (no query) and its buttons. Kept on the phone. */
    static volatile String lastSeen = "";
    /** The new post's link, when the network showed one as it went out. */
    static volatile String postUrl = "";

    static final String SNAPSHOT = "(function(){var b=[],n=document.querySelectorAll('[role=button],button');"
            + "for(var i=0;i<n.length&&b.length<15;i++){var t=(n[i].getAttribute('aria-label')||n[i].innerText||'').trim();"
            + "if(t&&t.length<40&&b.indexOf(t)<0)b.push(t);}"
            + "return location.host+location.pathname+' | '+(document.title||'').slice(0,60)+' | buttons: '+b.join(', ');})()";

    /** A real tap on the page, in the view's own pixels. A script click never opens Facebook's picture chooser. */
    static void finger(WebView w, String xy) {
        int comma = xy == null ? -1 : xy.indexOf(',');
        if (w == null || comma <= 0) {
            return;
        }
        try {
            float x = Float.parseFloat(xy.substring(0, comma).trim());
            float y = Float.parseFloat(xy.substring(comma + 1).trim());
            float scale = w.getScale();
            if (scale < 0.5f) {
                scale = w.getResources().getDisplayMetrics().density;
            }
            x *= scale;
            y *= scale;
            long t = android.os.SystemClock.uptimeMillis();
            android.view.MotionEvent down = android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0);
            android.view.MotionEvent up = android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x, y, 0);
            w.dispatchTouchEvent(down);
            w.dispatchTouchEvent(up);
            down.recycle();
            up.recycle();
        } catch (RuntimeException ignored) {
            // a bad point is skipped; the next look tries another way to put the picture in
        }
    }

    /** One go at the page from {@code url}: the steps run until done, signed out, no picture or the time is up. */
    private static String attempt(Context c, Platform p, String url, String js, String setImage, final long budget) {
        final String[] missed = {""};
        final Context app = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        final CountDownLatch done = new CountDownLatch(1);
        final String[] stage = {"waiting"};
        final WebView[] holder = new WebView[1];
        final android.view.ViewGroup[] ghost = new android.view.ViewGroup[1];
        final boolean[] dropped = {false};
        main.post(() -> {
            try {
                android.view.ViewGroup onScreen = PostWindow.frame();
                // not on the posting screen: an invisible window, where allowed, so the page runs as if seen
                ghost[0] = onScreen == null ? PostWindow.ghost(app) : null;
                // on the posting screen when it is open (the page drawn and run as the person would see it), else hidden
                WebView w = new WebView(onScreen != null ? onScreen.getContext() : app);
                holder[0] = w;
                WebSettings s = w.getSettings();
                s.setJavaScriptEnabled(true);
                s.setDomStorageEnabled(true);
                s.setAllowFileAccess(false);
                s.setAllowContentAccess(true);
                s.setUserAgentString(SocialWeb.userAgent(app, p));
                // Facebook text only: other people's pictures aren't fetched, so the page loads fast on a slow line;
                // the post's own picture is a file on the phone, so it still shows and uploads
                s.setBlockNetworkImage(SocialWeb.textOnly(p));
                CookieManager.getInstance().setAcceptCookie(true);
                w.setWebChromeClient(new android.webkit.WebChromeClient() {
                    @Override
                    public boolean onShowFileChooser(WebView view, android.webkit.ValueCallback<android.net.Uri[]> cb,
                            android.webkit.WebChromeClient.FileChooserParams params) {
                        android.net.Uri[] uris = null;
                        try {
                            uris = chooserUris(app);
                        } catch (RuntimeException ignored) {
                            uris = null;
                        }
                        cb.onReceiveValue(uris);
                        return true;
                    }
                });
                if (onScreen != null) {
                    onScreen.removeAllViews();
                    onScreen.addView(w, new android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                } else if (ghost[0] != null) {
                    ghost[0].addView(w, new android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                            android.view.ViewGroup.LayoutParams.MATCH_PARENT));
                } else {
                    w.measure(android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                            android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY));
                    w.layout(0, 0, 1080, 2400);
                }
                w.setWebViewClient(new WebViewClient() {
                    @Override
                    public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                        return !p.owns(request.getUrl().toString()); // the network's own pages only
                    }

                    @Override
                    public void onReceivedError(WebView view, WebResourceRequest request, android.webkit.WebResourceError error) {
                        if (request.isForMainFrame()) {
                            dropped[0] = true; // "Webpage not available": the connection went, not the page
                        }
                    }
                });
                final long until = System.currentTimeMillis() + budget; // longer for a video: it uploads first
                Runnable tick = new Runnable() {
                    void steps() {
                        w.evaluateJavascript(js, value -> {
                            String st = value == null ? "" : value.replace("\"", "");
                            if (st.startsWith("press:")) {
                                // Post pressed with a real finger
                                stage[0] = "clicked";
                                PostWindow.report("clicked");
                                finger(w, st.substring(6));
                                main.postDelayed(this, 1200);
                                return;
                            }
                            if (st.startsWith("tap:")) {
                                // the page asked for a real finger (its picture row ignores a script click)
                                stage[0] = "imgopen";
                                PostWindow.report("imgopen");
                                finger(w, st.substring(4));
                                main.postDelayed(this, 800);
                                return;
                            }
                            stage[0] = st;
                            PostWindow.report(st);
                            boolean before = !"clicked".equals(st) && !"checking".equals(st) && !"done".equals(st) && !"gone".equals(st);
                            if (dropped[0] && before) {
                                stage[0] = "offline";
                            }
                            UploadMeter up = UploadMeter.current();
                            // a video whose upload sent nothing for two minutes: the line is stuck, so it stops early
                            boolean stuck = up != null && ("disabled".equals(st) || st.startsWith("img"))
                                    && up.stalled(System.currentTimeMillis(), 120_000);
                            if ("done".equals(st) || "gone".equals(st) || "signedout".equals(st) || "noimage".equals(st) || "offline".equals(stage[0])
                                    || stuck || System.currentTimeMillis() > until) {
                                w.evaluateJavascript("(window.__dv&&window.__dv.missed||[]).join(', ')", m -> {
                                    missed[0] = m == null ? "" : m.replace("\"", "");
                                    if ("done".equals(stage[0])) {
                                        w.evaluateJavascript("(window.__dv&&window.__dv.url)||''", u -> {
                                            String link = u == null ? "" : u.replace("\"", "").trim();
                                            postUrl = link.startsWith("https://") ? link : "";
                                            done.countDown();
                                        });
                                        return;
                                    }
                                    // where the page was and what it offered, for the log when it didn't go out
                                    w.evaluateJavascript(SNAPSHOT, v -> {
                                        lastSeen = v == null ? "" : v.replace("\\\"", "'").replace("\"", "");
                                        done.countDown();
                                    });
                                });
                            } else {
                                main.postDelayed(this, pace(st));
                            }
                        });
                    }

                    @Override
                    public void run() {
                        if (done.getCount() == 0) {
                            return;
                        }
                        if (setImage != null) {
                            // the picture is on the page before the steps run, so the first tick is not wasted
                            w.evaluateJavascript("!!window.__dvimg", has -> {
                                if (!"true".equals(has)) {
                                    w.evaluateJavascript(setImage, v -> steps());
                                } else {
                                    steps();
                                }
                            });
                        } else {
                            steps();
                        }
                    }
                };
                w.loadUrl(url);
                main.postDelayed(tick, 3_000); // the page draws its composer after it loads
            } catch (RuntimeException e) {
                stage[0] = "nowebview";
                done.countDown();
            }
        });
        try {
            done.await(budget + 10_000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        main.post(() -> {
            if (holder[0] != null) {
                holder[0].stopLoading();
                if (holder[0].getParent() instanceof android.view.ViewGroup) {
                    ((android.view.ViewGroup) holder[0].getParent()).removeView(holder[0]);
                }
                holder[0].destroy();
            }
            if (ghost[0] != null) {
                PostWindow.unghost(app, ghost[0]);
                ghost[0] = null;
            }
        });
        CookieManager.getInstance().flush();
        return stage[0];
    }
}
