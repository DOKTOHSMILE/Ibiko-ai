package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * A flier the model designs as layers for Fabric.js (MIT, bundled in the app's assets at lib/fabric.min.js), drawn on
 * the phone and editable afterwards: Ibiko is the tool, the model brings the design. The model writes a Fabric.js 5
 * canvas JSON (shapes, paths, gradients, shadows, text boxes in any Google font) with each real photo as an image
 * layer whose src is "photo:N": Ibiko fits photo N into that box, cropped to fill it. The page keeps the layers as
 * data, so the owner can move, resize and retype them later ({@code ai.ibiko.chat.ui.FlierEditActivity}). Pure Java.
 */
public final class FlierDesign {
    /** Where the page asks for the library; the drawing page serves it from the app's own files, offline. */
    public static final String LIBRARY = "https://ibiko.local/lib/fabric.min.js";
    /** The assets the drawing page may serve, by the path asked for. */
    public static final String[] ASSETS = {"lib/fabric.min.js"};
    /** The data block that holds the layers in a flier page. */
    static final String START = "<script type=\"application/json\" id=\"flier\">", END = "</script>";

    private FlierDesign() {
    }

    /** What the model is told: design the flier as Fabric.js layers. */
    public static String system(int w, int h) {
        return "You are a senior graphic designer making an advertising flier with Fabric.js 5. Design all of it yourself:"
                + " composition, background, colour palette, shapes, illustration, type and hierarchy. Reply with ONE JSON"
                + " object only, a Fabric.js 5 canvas: {\"version\":\"5.3.0\",\"background\":\"#rrggbb\",\"objects\":[...]} for a"
                + " canvas of exactly " + w + " by " + h + " pixels (left and top in pixels; originX and originY left/top"
                + " unless you set them). Use any Fabric object: rect (rx, ry), circle, ellipse, triangle, polygon and polyline"
                + " (points), line, path (SVG path data), group, textbox (text, fontFamily from Google Fonts, fontSize,"
                + " fontWeight, fontStyle, lineHeight, charSpacing, textAlign, width, fill, stroke, shadow), with fill as a"
                + " colour or a gradient {\"type\":\"linear\" or \"radial\",\"coords\":{...},\"colorStops\":[{\"offset\":0,"
                + "\"color\":\"#...\"}]}, plus opacity, angle, shadow {\"color\",\"blur\",\"offsetX\",\"offsetY\"}, stroke,"
                + " strokeWidth and clipPath. Draw realistic, polished artwork with paths, layered gradients, light and shadow,"
                + " not flat clip-art. For each real photo add {\"type\":\"image\",\"src\":\"photo:N\",\"left\",\"top\",\"width\","
                + "\"height\"} where it goes (the box it fills, cropped to fit; angle, shadow and a clipPath for a round or"
                + " shaped frame are fine). Every word in textbox objects, large and readable at phone size, clear of the"
                + " others and inside the canvas with a margin.";
    }

    /** What the flier must carry, added to the post's brief. */
    public static String rules(int photos) {
        return "\nPut on the flier exactly: the headline and the line given, the business name, the call to act given and"
                + " the phone number given (to call or WhatsApp). No web address, link, email or other contact; a price only"
                + " as the brief gives it." + (photos == 0 ? "" : "\nPhotos: " + photos + " real photos go on it, as image"
                + " layers with src \"photo:1\" to \"photo:" + photos + "\".");
    }

    /** The layers from the model's reply (the JSON object with "objects"), as compact JSON; "" when there are none. */
    public static String layers(String reply) {
        if (reply == null) {
            return "";
        }
        String r = reply.replaceAll("(?s)<think>.*?(</think>|$)", "").replaceAll("(?s)```(?:json)?", "");
        int a = r.indexOf('{'), b = r.lastIndexOf('}');
        if (a < 0 || b <= a) {
            return "";
        }
        try {
            Map<String, Object> m = MiniJson.obj(MiniJson.parse(r.substring(a, b + 1)));
            List<Object> objects = MiniJson.list(m.get("objects"));
            if (objects.isEmpty()) {
                return "";
            }
            return MiniJson.write(m);
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** Every word on the flier, from its text layers (and the text in groups). */
    static List<String> words(Object objects) {
        List<String> out = new ArrayList<String>();
        for (Object o : MiniJson.list(objects)) {
            Map<String, Object> m = MiniJson.obj(o);
            String type = MiniJson.str(m.get("type"), "").toLowerCase(Locale.ROOT);
            if (type.contains("text")) {
                out.add(MiniJson.str(m.get("text"), ""));
            }
            if (m.get("objects") != null) {
                out.addAll(words(m.get("objects")));
            }
        }
        return out;
    }

    /** The photo numbers the layers ask for ("photo:N"). */
    static List<Integer> photos(Object objects) {
        List<Integer> out = new ArrayList<Integer>();
        for (Object o : MiniJson.list(objects)) {
            Map<String, Object> m = MiniJson.obj(o);
            String src = MiniJson.str(m.get("src"), "");
            if (src.matches("photo:\\d+")) {
                out.add(Integer.parseInt(src.substring(6)));
            }
            if (m.get("objects") != null) {
                out.addAll(photos(m.get("objects")));
            }
        }
        return out;
    }

    /** What is wrong with the layers, in words to tell the model; "" when they can go out. */
    public static String problem(String layers, String headline, String phone, int photos) {
        if (layers == null || layers.isEmpty()) {
            return "No Fabric.js canvas JSON came back. Reply with the one JSON object only, with its \"objects\".";
        }
        Map<String, Object> m = MiniJson.obj(MiniJson.parse(layers));
        StringBuilder page = new StringBuilder("<body>");
        for (String w : words(m.get("objects"))) {
            page.append("<p>").append(DesignGen.esc(w)).append("</p>");
        }
        String why = AdDirector.posterProblem(page.append("</body>").toString(), headline, phone);
        if (!why.isEmpty()) {
            return why.replace("No HTML page came back. Reply with one complete HTML document only.", "It had no words.");
        }
        if (photos > 0 && photos(m.get("objects")).isEmpty()) {
            return "The photos weren't on it. Add an image layer with src \"photo:1\" (to \"photo:" + photos + "\") where each goes.";
        }
        return "";
    }

    /** The Google Fonts families the text layers use (at most 4), to load before drawing. */
    static List<String> fonts(Object objects) {
        List<String> out = new ArrayList<String>();
        for (Object o : MiniJson.list(objects)) {
            Map<String, Object> m = MiniJson.obj(o);
            String f = MiniJson.str(m.get("fontFamily"), "").replace("'", "").replace("\"", "").split(",")[0].trim();
            if (f.matches("[A-Za-z0-9 ]{3,40}") && !out.contains(f) && !f.matches("(?i)sans-serif|serif|monospace|arial|helvetica|times new roman")) {
                out.add(f);
            }
            if (m.get("objects") != null) {
                for (String g : fonts(m.get("objects"))) {
                    if (!out.contains(g)) {
                        out.add(g);
                    }
                }
            }
        }
        return out.size() > 4 ? out.subList(0, 4) : out;
    }

    /**
     * The page that draws the layers at {@code w} by {@code h}: the library, the fonts, the photos (by the addresses
     * the drawing step fills in) and the layers as data. {@code edit}: the owner can move, resize and retype them.
     * While it draws, {@code window.__ready} is false; {@code window.__failed} when it couldn't draw.
     */
    public static String page(String layers, int w, int h, List<String> photos, boolean edit) {
        Map<String, Object> m = MiniJson.obj(MiniJson.parse(layers));
        StringBuilder s = new StringBuilder("<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=")
                .append(w).append("\"><style>html,body{margin:0;padding:0;width:").append(w).append("px;height:").append(h)
                .append("px;overflow:hidden;background:#fff}canvas{display:block}</style>");
        List<String> fonts = fonts(m.get("objects"));
        if (!fonts.isEmpty()) {
            StringBuilder q = new StringBuilder();
            for (String f : fonts) {
                q.append(q.length() == 0 ? "" : "&").append("family=").append(f.replace(' ', '+')).append(":ital,wght@0,400;0,700;0,900;1,700");
            }
            s.append("<link rel=\"stylesheet\" href=\"https://fonts.googleapis.com/css2?").append(q).append("&display=block\">");
        }
        s.append("<script>window.__ready=false;</script><script src=\"").append(LIBRARY).append("\"></script></head><body>");
        s.append("<canvas id=\"c\" width=\"").append(w).append("\" height=\"").append(h).append("\"></canvas><div style=\"display:none\">");
        for (int i = 0; i < photos.size(); i++) {
            s.append("<img id=\"photo").append(i + 1).append("\" src=\"").append(DesignGen.esc(photos.get(i))).append("\">");
        }
        s.append("</div>").append(START).append(layers.replace("</", "<\\/")).append(END);
        s.append("<script>").append(SCRIPT.replace("EDIT", edit ? "true" : "false").replace("FONTS", MiniJson.write(new ArrayList<Object>(fonts))))
                .append("</script></body></html>");
        return s.toString();
    }

    /** The layers kept in a flier page; "" when the page isn't a flier. */
    public static String layersOf(String page) {
        if (page == null) {
            return "";
        }
        int a = page.indexOf(START);
        int b = a < 0 ? -1 : page.indexOf(END, a + START.length());
        return a < 0 || b < 0 ? "" : page.substring(a + START.length(), b).replace("<\\/", "</");
    }

    /** The photos a flier page shows, in order (as the page was written, before the drawing step filled them in). */
    public static List<String> photosOf(String page) {
        List<String> out = new ArrayList<String>();
        java.util.regex.Matcher mm = java.util.regex.Pattern.compile("<img id=\"photo(\\d+)\" src=\"([^\"]*)\">").matcher(page == null ? "" : page);
        while (mm.find()) {
            out.add(mm.group(2).replace("&amp;", "&").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">").replace("&#39;", "'"));
        }
        return out;
    }

    /** The canvas size a flier page was laid out for: {width, height}; null when it isn't a flier. */
    public static int[] sizeOf(String page) {
        java.util.regex.Matcher mm = java.util.regex.Pattern.compile("<canvas id=\"c\" width=\"(\\d+)\" height=\"(\\d+)\"").matcher(page == null ? "" : page);
        return mm.find() ? new int[]{Integer.parseInt(mm.group(1)), Integer.parseInt(mm.group(2))} : null;
    }

    /**
     * The page's own script: the photo layers take the real photos (fitted to their boxes), the fonts load (4 s at
     * most), then the layers are drawn. In editing, {@code window.__save()} gives the layers back with the photos as
     * "photo:N" again, and the helpers add, retype, recolour and remove layers.
     */
    static final String SCRIPT = "(function(){var edit=EDIT,fonts=FONTS;"
            + "function fit(img,bw,bh){var el=img.getElement();var nw=el.naturalWidth||el.width,nh=el.naturalHeight||el.height;"
            + "if(!nw||!nh||!bw||!bh)return;var s=Math.max(bw/nw,bh/nh);"
            + "img.set({cropX:(nw-bw/s)/2,cropY:(nh-bh/s)/2,width:bw/s,height:bh/s,scaleX:s,scaleY:s});}"
            + "function prep(list){(list||[]).forEach(function(o){if(o&&o.type==='image'&&typeof o.src==='string'&&/^photo:\\d+$/.test(o.src)){"
            + "var n=+o.src.slice(6),el=document.getElementById('photo'+n);o.photo=n;"
            + "if(o.boxW==null){o.boxW=(o.width||300)*(o.scaleX||1);o.boxH=(o.height||300)*(o.scaleY||1);}"
            + "o.scaleX=1;o.scaleY=1;delete o.cropX;delete o.cropY;o.src=el&&el.src?el.src:'';}"
            + "if(o&&o.text!=null&&typeof o.fontFamily==='string'&&!/[',\"]/.test(o.fontFamily))o.fontFamily=\"'\"+o.fontFamily+\"', sans-serif\";"
            + "if(o&&o.objects)prep(o.objects);});}"
            + "function go(){try{var data=JSON.parse(document.getElementById('flier').textContent);prep(data.objects);"
            + "var cv=edit?new fabric.Canvas('c',{preserveObjectStacking:true}):new fabric.StaticCanvas('c',{enableRetinaScaling:false});"
            + "window.__canvas=cv;cv.loadFromJSON(data,function(){cv.renderAll();window.__ready=true;},"
            + "function(o,obj){if(obj&&o&&o.photo){obj.photo=o.photo;fit(obj,o.boxW,o.boxH);}});}"
            + "catch(e){window.__failed=String(e);window.__ready=true;}}"
            + "if(!window.fabric){window.__failed='no library';window.__ready=true;return;}"
            + "fabric.Object.prototype.objectCaching=false;"
            + "fabric.Text.prototype.fontFamily='sans-serif';"
            + "var waits=(fonts||[]).map(function(f){return document.fonts?document.fonts.load('700 40px \"'+f+'\"').catch(function(){}):0;});"
            + "var started=false;function start(){if(!started){started=true;go();}}"
            + "Promise.all(waits).then(start,start);setTimeout(start,4000);"
            + "window.__save=function(){var cv=window.__canvas;if(!cv)return '';"
            // Fabric 5.3 can't write out per-letter styles it never had (stylesToArray throws): the layers carry none
            + "(function plain(list){list.forEach(function(o){if(o.text!=null)o.styles={};if(o.getObjects)plain(o.getObjects());});})(cv.getObjects());"
            + "var j=cv.toJSON(['photo']);(function back(list,objs){(list||[]).forEach(function(o,i){var ob=objs&&objs[i];"
            + "if(o.type==='image'&&ob&&ob.photo){o.src='photo:'+ob.photo;o.boxW=ob.width*ob.scaleX;o.boxH=ob.height*ob.scaleY;"
            + "o.width=o.boxW;o.height=o.boxH;o.scaleX=1;o.scaleY=1;delete o.cropX;delete o.cropY;delete o.filters;delete o.resizeFilter;}"
            + "if(o.objects&&ob&&ob.getObjects)back(o.objects,ob.getObjects());});})(j.objects,cv.getObjects());"
            + "return JSON.stringify(j);};"
            + "window.__text=function(){var o=window.__canvas&&window.__canvas.getActiveObject();return o&&o.text!=null?o.text:null;};"
            + "window.__setText=function(t){var o=window.__canvas.getActiveObject();if(o&&o.text!=null){o.set('text',t);window.__canvas.requestRenderAll();}};"
            + "window.__addText=function(t){var cv=window.__canvas;var o=new fabric.Textbox(t,{left:cv.width*0.1,top:cv.height*0.4,"
            + "width:cv.width*0.8,fontSize:Math.round(cv.width/14),fontWeight:'bold',fill:'#ffffff',fontFamily:'sans-serif',"
            + "shadow:{color:'rgba(0,0,0,0.5)',blur:8,offsetX:0,offsetY:3}});cv.add(o);cv.setActiveObject(o);cv.requestRenderAll();};"
            + "window.__colour=function(c){var o=window.__canvas.getActiveObject();if(o){o.set('fill',c);window.__canvas.requestRenderAll();}};"
            + "window.__remove=function(){var cv=window.__canvas,o=cv.getActiveObject();if(o){cv.remove(o);cv.discardActiveObject();cv.requestRenderAll();}};"
            + "window.__front=function(){var cv=window.__canvas,o=cv.getActiveObject();if(o){cv.bringToFront(o);cv.requestRenderAll();}};"
            + "})();";
}
