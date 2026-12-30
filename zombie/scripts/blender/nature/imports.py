"""imports.py : writes the Godot import settings next to the nature assets (compressed, mipmapped textures; meshes
without automatic LODs, which ruin leaf cards)."""
import glob, os
A = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', '..', '..', 'godot', 'assets', 'nature')
TEX = '''[remap]

importer="%s"
type="%s"

[deps]

source_file="res://assets/nature/%s"

[params]

compress/mode=2
compress/high_quality=%s
compress/lossy_quality=0.7
compress/hdr_compression=1
%scompress/channel_pack=0
mipmaps/generate=true
mipmaps/limit=-1
%s'''
T2 = '''roughness/mode=0
roughness/src_normal=""
process/fix_alpha_border=false
process/premult_alpha=false
process/normal_map_invert_y=false
process/hdr_as_srgb=false
process/hdr_clamp_exposure=false
process/size_limit=0
detect_3d/compress_to=0
'''
GLB = '''[remap]

importer="scene"
importer_version=1
type="PackedScene"

[deps]

source_file="res://assets/nature/%s"

[params]

nodes/root_type=""
nodes/root_name=""
nodes/apply_root_scale=true
nodes/root_scale=1.0
nodes/import_as_skeleton_bones=false
nodes/use_node_type_suffixes=false
meshes/ensure_tangents=false
meshes/generate_lods=%s
meshes/create_shadow_meshes=%s
meshes/light_baking=0
meshes/lightmap_texel_size=0.2
meshes/force_disable_compression=false
skins/use_named_skins=true
animation/import=false
materials/extract=0
'''


def layers(f):
    """arrays are stacked top to bottom: name.<n>.webp"""
    p = os.path.basename(f).split('.'); return int(p[1]) if len(p) > 2 and p[1].isdigit() else 0


def main(force=False):
    for f in sorted(glob.glob(A + '/*')):
        b = os.path.basename(f); o = f + '.import'
        if b.endswith('.import') or (os.path.exists(o) and not force): continue
        if b.endswith(('.webp', '.png', '.jpg')):
            n = layers(f); hq = 'true' if any(k in b for k in ('ground_n', 'bark')) else 'false'
            s = TEX % ('2d_array_texture' if n else 'texture', 'CompressedTexture2DArray' if n else 'CompressedTexture2D', b, hq, '' if n else 'compress/normal_map=0\n',
                       ('slices/horizontal=%d\nslices/vertical=%d\n' % ((2, n // 2) if b.startswith('ground') else (1, n))) if n else T2)
            if b == 'ground_mask.png': s = s.replace('compress/mode=2', 'compress/mode=0')          # read as data: no block artefacts
        elif b.endswith('.glb'):
            rock = False; s = GLB % (b, 'true' if rock else 'false', 'true' if rock else 'false')
        else: continue
        open(o, 'w').write(s); print('import settings for', b)


if __name__ == '__main__':
    import sys; main('--force' in sys.argv)
