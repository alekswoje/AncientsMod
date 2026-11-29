package com.aleks.ancientsmod.net.payload;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MiningTreePayloadTest {
    @Test void readsEveryRealServerViewAndKeepsClassTreesSeparate() throws Exception {
        for(int view=0;view<7;view++) {
            byte[] body;
            try(var in=getClass().getClassLoader().getResourceAsStream("mining-tree-"+view+".bin")) {
                assertNotNull(in);body=in.readAllBytes();
            }
            var l=HunterTreeLayoutPayload.decode(body);
            assertEquals(view==0?487:13,l.nodes().size());
            assertEquals(1,l.nodes().stream().filter(n->n.kind()==0).count());
            assertEquals(view==0?4:0,l.nodes().stream().filter(n->n.kind()==4).count());
            assertEquals(11,l.stats().size());
            for(var n:l.nodes()) {
                assertTrue(Float.isFinite(n.px())&&Float.isFinite(n.py()));
                assertTrue(n.stat()<l.stats().size());assertTrue(n.ability()<l.abilities().size());
            }
            assertEquals(0,l.labels().size());
            if(view>0)assertTrue(l.nodes().stream().noneMatch(n->n.stat()>=0),"Class nodes use their own descriptions");
        }
    }
    /** A tree with more than 127 ability nodes: the one-byte ability index is unsigned, 255 means none. */
    @Test void readsAbilityIndexesPast127() throws Exception {
        int abilities = 200;
        var bytes = new java.io.ByteArrayOutputStream();
        var out = new java.io.DataOutputStream(bytes);
        varInt(out, 3); varInt(out, 1); varInt(out, abilities + 1);
        for (int i = 0; i <= abilities; i++) {
            out.writeShort(i); out.writeShort(0); out.writeFloat(i); out.writeFloat(0); out.writeBoolean(false);
            boolean stat = i == abilities;
            out.writeByte(stat ? 1 : 3); out.writeByte(13); out.writeByte(stat ? 0 : -1); out.writeByte(stat ? -1 : i);
        }
        varInt(out, 0);
        varInt(out, 1); string(out, "Ore Gain"); string(out, "increased ore"); out.writeInt(0xFFFFFF); out.writeFloat(0.07f); out.writeFloat(0.17f);
        varInt(out, abilities);
        for (int i = 0; i < abilities; i++) { string(out, "Ability " + i); out.writeBoolean(false); varInt(out, 0); }
        varInt(out, 0);
        var l = HunterTreeLayoutPayload.decode(bytes.toByteArray());
        assertEquals(abilities, l.abilities().size());
        for (int i = 0; i < abilities; i++) {
            assertEquals(i, l.nodes().get(i).ability());
            assertEquals("Ability " + i, l.abilities().get(l.nodes().get(i).ability()).name());
        }
        assertEquals(-1, l.nodes().get(abilities).ability());
        assertEquals(0, l.nodes().get(abilities).stat());
    }

    private static void varInt(java.io.DataOutputStream out, int v) throws java.io.IOException {
        while ((v & ~0x7F) != 0) { out.writeByte((v & 0x7F) | 0x80); v >>>= 7; }
        out.writeByte(v);
    }

    private static void string(java.io.DataOutputStream out, String s) throws java.io.IOException {
        byte[] b = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        varInt(out, b.length); out.write(b);
    }
}
