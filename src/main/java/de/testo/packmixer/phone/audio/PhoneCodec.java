package de.testo.packmixer.phone.audio;

/** One 20ms mono speech frame per datagram, 24 kHz signed 16-bit little endian.
 * Both endpoints explicitly opt in. Audio devices continue to run at 48 kHz. */
public final class PhoneCodec implements VoiceBackend.Codec {
    public static final String ID="pcm24-v1";
    public byte[] encode(short[] input){
        if(input==null||input.length!=960)return null;
        byte[] out=new byte[960];
        for(int i=0;i<960;i+=2){
            int sample=(input[Math.max(i-1,0)]+2*input[i]+input[i+1])/4;
            out[i]=(byte)sample;
            out[i+1]=(byte)(sample>>8);
        }
        return out;
    }
    public short[] decode(byte[] data){
        if(data==null||data.length!=960)return null;
        short[] out=new short[960];
        for(int i=0;i<960;i+=2)out[i]=(short)((data[i]&255)|(data[i+1]<<8));
        for(int i=1;i<959;i+=2)out[i]=(short)((out[i-1]+out[i+1])/2);
        out[959]=out[958];
        return out;
    }
    public void close(){}
}
