import json,math,numpy as np,sys
F=r"C:\Users\Josh\Documents\LanternLive\mc-gunbench\src\main\resources\assets\lanternring\gun_fit.json"
pieces={
 "sight1":[.039,.129,0],"sight2":[0,.128,0],"sight3":[.085,.141,0],"sight3_rail":[.085,.141,0],"scope_big":[.11,.052,0],
 "silencer1":[.197,.114,0],"silencer2":[.197,.114,0],"silencer3":[.197,.114,0],"comp1":[.197,.114,0],"comp2":[.197,.114,0],"comp3":[.197,.114,0],
 "light1":[.1,.091,0],"light2":[.1,.091,0],"light3":[.104,.091,0],"laser1":[.1,.091,0],"laser2":[.083,.069,0],"laser3":[.063,.093,.011],
 "grip1":[.023,.089,0],"grip2":[.023,.089,0],"grip3":[.023,.089,0]}
RAIL=lambda x,y,s=1:{"at":[x,y,0],"scale":s}
R=lambda x,y,z,s=1.2,roll=-90:{"at":[x,y,z],"scale":s,"roll":roll}
def rifle(top,rail,muz,bore,side,fore,mag,stock,sx,bz,ms,fs=1.15,magp=0,sts=1.25):
    z=side
    return {"sight1":{"at":[sx,top,0],"scale":1.5},"sight3":{"at":[sx,top,0],"scale":1.45},"scope_big":{"at":[sx+.02,top-.004,0],"scale":1},
     "muzzle":{"at":[muz,bore,0],"scale":ms},"light":R(fore+.03,rail,z),"laser":R(fore+.03,rail,-z,1.2,90),"laser3":{"at":[fore+.03,rail,-z],"scale":1.3,"roll":180},
     "grip":{"at":[fore,bz,0],"scale":fs},"mag":{"at":mag,"scale":1,"pitch":magp},"stock":{"at":stock,"scale":sts}}
guns={
 "pistol_1911":{"laser2":{"at":[.108,.092,0],"scale":1.15},"laser_beside":{"at":[.108,.098,-.0125],"scale":1,"roll":90},"laser3":{"at":[.063,.093,.0125],"scale":1},"stock":{"at":[-.008,.066,0],"scale":.85},
   "sight1":0,"sight2":0,"sight3":0,"muzzle":0,"light":0,"laser1":0,"mag":0,"grip":0},
 "deagle":{"sight1":{"at":[.042,.142,0],"scale":1.3},"sight2":{"at":[.002,.142,0],"scale":[1.32,1.15,1.15]},"sight3":{"at":[.1,.146,0],"scale":1.3},
   "muzzle":{"at":[.268,.127,0],"scale":1.35},"light":RAIL(.135,.081,1.2),"laser":RAIL(.135,.081,1.2),"laser2":RAIL(.14,.081,1.25),"laser_beside":{"at":[.14,.092,-.0195],"scale":1.1,"roll":90},"laser3":{"at":[.15,.09,.0195],"scale":1.2},
   "grip":{"at":[.026,.083,0],"scale":[1.22,1.03,1.28]},"mag":{"at":[.006,-.017,0],"scale":[.9,.9,1.15],"pitch":-16},"stock":{"at":[-.012,.066,0],"scale":1}},
 "five_seven":{"sight1":{"at":[.04,.131,0],"scale":1.15},"sight2":{"at":[.003,.129,0],"scale":1.0},"sight3":{"at":[.08,.132,0],"scale":1.15},
   "muzzle":{"at":[.201,.1165,0],"scale":1.05},"light":RAIL(.118,.088,1.1),"laser":RAIL(.118,.088,1.1),"laser2":RAIL(.122,.088,1.15),"laser_beside":{"at":[.125,.095,-.0135],"scale":1,"roll":90},"laser3":{"at":[.13,.095,.0135],"scale":1.1},
   "grip":{"at":[.026,.083,0],"scale":[1.12,1.1,1.0]},"mag":{"at":[-.002,-.054,0],"scale":[.86,.8,.9],"pitch":-16},"stock":{"at":[-.01,.072,0],"scale":.95}},
 "an94":rifle(.062,.022,.642,.04,.0215,.4,[.27,-.158,0],[-.012,.03,0],.16,-.001,1.25,1.1,15,1.1),
 "awm":rifle(.058,.0,.9,.036,.021,.295,[.158,-.061,0],[-.05,.012,0],.09,-.025,1.35,1.2,0,1.15),
}
guns["awm"]["scope_big"]={"at":[.11,.052,0],"scale":1}
guns["an94"]["grip"]={"at":[.4,-.001,0],"scale":1.1}
import copy
guns["five_seven_kit"]=copy.deepcopy(guns["five_seven"]);guns["awm_kit"]=copy.deepcopy(guns["awm"]);guns["awm_long"]=copy.deepcopy(guns["awm"]);guns["awm_long"]["muzzle"]={"at":[.85,.036,0],"scale":1.3}
def main():
    json.dump({"about":"GUNBENCH: where each part sits. A piece's own contact point (pieces) goes to the gun's mount (guns: by piece id, else by slot), metres, barrel along +x, up +y; roll turns it round the barrel, pitch tips it. 0: it was made in this gun's own space.","pieces":pieces,"guns":guns},open(F,"w"),indent=1)
main()
def mount(gun,piece,slot):
    g=guns[gun];m=g.get(piece,g.get(slot));
    if m==0: return np.eye(4)
    s=m["scale"];s=s if isinstance(s,list) else [s]*3;M=np.eye(4);r=math.radians(m.get("roll",0));p=math.radians(m.get("pitch",0))
    Rx=np.array([[1,0,0],[0,math.cos(r),-math.sin(r)],[0,math.sin(r),math.cos(r)]]);Rz=np.array([[math.cos(p),-math.sin(p),0],[math.sin(p),math.cos(p),0],[0,0,1]])
    M[:3,:3]=Rz@Rx@np.diag(s);M[:3,3]=np.array(m["at"])-M[:3,:3]@np.array(pieces.get(piece,[0,0,0]));return M
