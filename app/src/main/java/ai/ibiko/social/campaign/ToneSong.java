package ai.ibiko.social.campaign;

import ai.ibiko.brain.MiniJson;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * A video's music as the model composes it for Tone.js (MIT, bundled at assets/lib/tone.js), rendered on the phone
 * offline ({@code ToneMusic}): any of Tone's synthesizers and effects with any of their settings, the model's own
 * notes and rhythms. The model writes data, not code, so nothing it writes runs:
 * <pre>
 * {"bpm":104,"swing":0.15,
 *  "instruments":{"bass":{"type":"MonoSynth","options":{"oscillator":{"type":"fmsquare"},"envelope":{"attack":0.01,"release":0.4}},
 *                         "volume":-6,"effects":[{"type":"Filter","options":{"frequency":900,"type":"lowpass"}}]},
 *                 "keys":{"type":"PolySynth","voice":"FMSynth","options":{"harmonicity":2},"volume":-12,
 *                         "effects":[{"type":"Reverb","options":{"decay":4,"wet":0.35}}]},
 *                 "kick":{"type":"MembraneSynth","volume":-4},"shaker":{"type":"NoiseSynth","options":{"envelope":{"decay":0.05}}}},
 *  "tracks":[{"instrument":"bass","loop":"2m","notes":[["0:0:0","A1","8n",0.9],["0:1:2","A1","16n"]]},
 *            {"instrument":"keys","loop":"4m","notes":[["0:0:0",["A3","C4","E4"],"2n"]]},
 *            {"instrument":"shaker","loop":"1m","notes":[["0:0:1",null,"16n",0.4]]}],
 *  "master":[{"type":"Compressor","options":{"threshold":-18,"ratio":3}}]}
 * </pre>
 * A note is [time ("bars:beats:sixteenths", or "4n" and the like), a note, a chord of notes or null (for noise),
 * duration, velocity 0 to 1]. A track repeats every "loop" (e.g. "2m" for two bars), or plays once when it has none.
 */
public final class ToneSong {
    /** The instruments and effects the page may build: Tone's own classes, by name. */
    static final List<String> INSTRUMENTS = Arrays.asList("Synth", "AMSynth", "FMSynth", "MonoSynth", "DuoSynth", "PluckSynth",
            "MembraneSynth", "MetalSynth", "NoiseSynth", "PolySynth");
    static final List<String> EFFECTS = Arrays.asList("Reverb", "FeedbackDelay", "PingPongDelay", "Chorus", "Distortion",
            "Phaser", "Filter", "Compressor", "Limiter", "AutoFilter", "AutoPanner", "AutoWah", "Tremolo", "Vibrato",
            "BitCrusher", "Chebyshev", "StereoWidener", "EQ3", "FrequencyShifter", "PitchShift", "JCReverb", "Freeverb");
    /** Where the page asks for the library; the rendering page serves it from the app's own files. */
    public static final String LIBRARY = "https://ibiko.local/lib/tone.js";
    /** The library in the app's assets. */
    public static final String ASSET = "lib/tone.js";

    private ToneSong() {
    }

    /** How the model writes the music. */
    public static final String HOW = "{\"bpm\":104,\"swing\":0.15,\"instruments\":{\"name\":{\"type\":\"one of Synth, AMSynth,"
            + " FMSynth, MonoSynth, DuoSynth, PluckSynth, MembraneSynth (kicks, toms, log drums), MetalSynth (hats, bells),"
            + " NoiseSynth (shakers, snares) or PolySynth (with \\\"voice\\\": a synth for chords)\",\"options\":{\"any Tone.js"
            + " options: oscillator type (sine, square, sawtooth, triangle, fat..., fm..., am...), envelope, filter,"
            + " harmonicity, modulationIndex, pitchDecay, octaves...\"},\"volume\":-8,\"effects\":[{\"type\":\"Reverb,"
            + " FeedbackDelay, PingPongDelay, Chorus, Distortion, Phaser, Filter, Compressor, AutoFilter, AutoPanner,"
            + " AutoWah, Tremolo, Vibrato, BitCrusher, Chebyshev, StereoWidener, EQ3, Freeverb...\",\"options\":{}}]}},"
            + "\"tracks\":[{\"instrument\":\"name\",\"loop\":\"2m\",\"notes\":[[\"bars:beats:sixteenths\",\"C4, a chord"
            + " [\\\"A3\\\",\\\"C4\\\",\\\"E4\\\"] or null for noise\",\"8n\",0.9]]}],\"master\":[{\"type\":\"Compressor\",\"options\":{}}]}";

    /**
     * True when the song can be played: an instrument Tone has, and a track playing it with at least one note. The
     * page checks the rest as it builds (a setting Tone doesn't know is ignored by Tone).
     */
    public static boolean playable(Object song) {
        Map<String, Object> m = MiniJson.obj(song);
        Map<String, Object> inst = MiniJson.obj(m.get("instruments"));
        if (inst.isEmpty()) {
            return false;
        }
        for (Object t : MiniJson.list(m.get("tracks"))) {
            Map<String, Object> tm = MiniJson.obj(t);
            Map<String, Object> i = MiniJson.obj(inst.get(MiniJson.str(tm.get("instrument"), "")));
            if (INSTRUMENTS.contains(MiniJson.str(i.get("type"), "")) && !MiniJson.list(tm.get("notes")).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /** The page that renders the song for {@code seconds}, offline, and hands the sound to the app in pieces. */
    public static String page(String song, double seconds) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"><script src=\"" + LIBRARY + "\"></script></head><body>"
                + "<script type=\"application/json\" id=\"song\">" + song.replace("</", "<\\/") + "</script><script>"
                + SCRIPT.replace("SECONDS", String.valueOf(Math.max(1, Math.min(180, seconds))))
                        .replace("INSTRUMENTS", MiniJson.write(new java.util.ArrayList<Object>(INSTRUMENTS)))
                        .replace("EFFECTS", MiniJson.write(new java.util.ArrayList<Object>(EFFECTS)))
                + "</script></body></html>";
    }

    /**
     * Builds the song from the data (only Tone's own instrument and effect classes, by name), renders it offline at
     * 44.1 kHz stereo and gives the app 16-bit samples, interleaved, base64 in pieces: {@code IbikoSound.piece(b64)},
     * then {@code IbikoSound.done()}, or {@code IbikoSound.fail(why)}.
     */
    static final String SCRIPT = "(function(){var out=window.IbikoSound||{piece:function(){},done:function(){},fail:function(e){console.log(e)}};"
            + "var INS=INSTRUMENTS,FX=EFFECTS,secs=SECONDS;"
            + "function fail(e){try{out.fail(String(e&&e.message||e));}catch(x){}window.__done=true;window.__failed=String(e);}"
            + "if(!window.Tone){fail('no library');return;}"
            + "var song;try{song=JSON.parse(document.getElementById('song').textContent);}catch(e){fail(e);return;}"
            + "function obj(o){return o&&typeof o==='object'&&!Array.isArray(o)?o:{};}"
            + "function effect(e){e=obj(e);if(FX.indexOf(e.type)<0)return null;try{return new Tone[e.type](obj(e.options));}catch(x){return null;}}"
            + "Tone.Offline(function(ctx){var waits=[];var t=ctx.transport;t.bpm.value=Math.max(40,Math.min(220,+song.bpm||100));"
            + "t.swing=Math.max(0,Math.min(1,+song.swing||0));"
            + "var masterFx=(Array.isArray(song.master)?song.master:[]).map(effect).filter(Boolean);"
            + "masterFx.forEach(function(f){if(f.ready)waits.push(f.ready);});"
            + "var bus=new Tone.Gain(1);if(masterFx.length){bus.chain.apply(bus,masterFx.concat([ctx.destination]));}else{bus.connect(ctx.destination);}"
            + "var made={};var ins=obj(song.instruments);Object.keys(ins).slice(0,12).forEach(function(k){var d=obj(ins[k]);"
            + "if(INS.indexOf(d.type)<0)return;var s;try{if(d.type==='PolySynth'){var v=INS.indexOf(d.voice)>=0&&d.voice!=='PolySynth'&&d.voice!=='NoiseSynth'"
            + "&&d.voice!=='PluckSynth'?d.voice:'Synth';s=new Tone.PolySynth(Tone[v],obj(d.options));}else{s=new Tone[d.type](obj(d.options));}}catch(x){return;}"
            + "if(typeof d.volume==='number')s.volume.value=Math.max(-60,Math.min(6,d.volume));"
            + "var fx=(Array.isArray(d.effects)?d.effects:[]).slice(0,6).map(effect).filter(Boolean);fx.forEach(function(f){if(f.ready)waits.push(f.ready);});"
            + "if(fx.length){s.chain.apply(s,fx.concat([bus]));}else{s.connect(bus);}made[k]={s:s,type:d.type};});"
            + "(Array.isArray(song.tracks)?song.tracks:[]).slice(0,16).forEach(function(tr){tr=obj(tr);var m=made[tr.instrument];if(!m)return;"
            + "var ev=(Array.isArray(tr.notes)?tr.notes:[]).slice(0,512).filter(Array.isArray).map(function(n){return {time:n[0],note:n[1],dur:n[2]||'8n',vel:typeof n[3]==='number'?Math.max(0,Math.min(1,n[3])):0.8};});"
            + "var p=new Tone.Part(function(time,e){try{if(m.type==='NoiseSynth'){m.s.triggerAttackRelease(e.dur,time,e.vel);}"
            + "else if(m.type==='MetalSynth'){m.s.triggerAttackRelease(e.note||200,e.dur,time,e.vel);}"
            + "else if(e.note!=null){m.s.triggerAttackRelease(e.note,e.dur,time,e.vel);}}catch(x){}},ev);"
            + "if(tr.loop){p.loop=true;p.loopEnd=tr.loop;}p.start(0);});"
            + "return Promise.all(waits).then(function(){t.start(0);});},secs,2,44100).then(function(buf){"
            + "var L=buf.getChannelData(0),R=buf.numberOfChannels>1?buf.getChannelData(1):L,n=L.length,CH=65536,pk=1e-9;"
            + "for(var q=0;q<n;q++){pk=Math.max(pk,Math.abs(L[q]),Math.abs(R[q]));}var g=pk>0.9?0.9/pk:1;"
            + "for(var at=0;at<n;at+=CH){var end=Math.min(n,at+CH),b=new Uint8Array((end-at)*4),k=0;"
            + "for(var i=at;i<end;i++){var l=Math.max(-1,Math.min(1,L[i]*g))*32767|0,r=Math.max(-1,Math.min(1,R[i]*g))*32767|0;"
            + "b[k++]=l&255;b[k++]=(l>>8)&255;b[k++]=r&255;b[k++]=(r>>8)&255;}"
            + "var s='';for(var j=0;j<b.length;j+=8192){s+=String.fromCharCode.apply(null,b.subarray(j,j+8192));}out.piece(btoa(s));}"
            + "out.done();window.__done=true;},fail);})();";
}
