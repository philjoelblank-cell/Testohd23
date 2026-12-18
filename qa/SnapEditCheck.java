package de.testo.packmixer.phone.ui;
import de.testo.packmixer.phone.snap.*;
import java.util.*;
public class SnapEditCheck {
    public static void main(String[] args)throws Exception {
        byte[] image=Photo.encode(new int[360*640],360,640,360,640,.95f);
        var edit=new SnapEdit(0);
        var photo=SnapMedia.photo(image);
        edit.before();edit.mark(.4f,.4f,.8f,.8f,"");edit.mark(.5f,.5f,0,0,"Snap ☀");
        edit.light=12;edit.contrast=16;edit.filter=2;
        var export=SnapEdit.export(photo,edit.state(),SnapMedia.MAX);
        if(Arrays.equals(export.encode(),image)||Photo.decode("check",export.encode())==null)throw new AssertionError();
        edit.undo();
        if(!Arrays.equals(image,SnapEdit.export(photo,edit.state(),SnapMedia.MAX).encode()))throw new AssertionError();
        System.out.println("SnapEdit PASS");
    }
}
