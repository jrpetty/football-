// Renderer and post-processing: ambient occlusion (N8AO), mipmap bloom,
// AgX tone mapping, colour grading, vignette, film grain, tilt-shift focus
// and SMAA, with quality presets tuned for desktop GPUs.
import { screenIs } from '../core/touch.js'
import * as THREE from 'three'
import {
  EffectComposer, RenderPass, EffectPass, Pass, BloomEffect, SMAAEffect, SMAAPreset, ToneMappingEffect, ToneMappingMode,
  VignetteEffect, NoiseEffect, TiltShiftEffect, BlendFunction, Effect, KernelSize,
} from 'postprocessing'
import { N8AOPostPass } from 'n8ao'
import { FowEffect } from './fow.js'

// what counts as a light worth a glow, in exposed (seen) brightness
const BLOOM = { threshold: 1.05, fpThreshold: 1.35, intensity: 0.75 }

const exposureFrag = /* glsl */ `
uniform float exposure;
void mainImage(const in vec4 inputColor, const in vec2 uv, out vec4 outputColor) {
  outputColor = vec4(inputColor.rgb * exposure, inputColor.a);
}`
class ExposureEffect extends Effect {
  constructor(exposure = 1) {
    super('ExposureEffect', exposureFrag, { uniforms: new Map([['exposure', new THREE.Uniform(exposure)]]) })
  }
}

// Film-style grade after tone mapping: cool shadows, warm highlights,
// a touch of contrast and controllable saturation.
const gradeFrag = /* glsl */ `
uniform float saturation;
uniform float contrast;
uniform float warmth;
uniform float coolShadows;
uniform vec3 tint;
void mainImage(const in vec4 inputColor, const in vec2 uv, out vec4 outputColor) {
  vec3 c = inputColor.rgb;
  float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
  c = mix(c, c * vec3(0.92, 0.97, 1.08), (1.0 - smoothstep(0.0, 0.45, l)) * coolShadows);
  c = mix(c, c * vec3(1.06, 1.0, 0.9), smoothstep(0.35, 1.0, l) * warmth);
  c *= tint;
  c = mix(vec3(l), c, saturation);
  // contrast pivots around mid-grey in perceptual space so shadows keep detail
  c = pow(max(c, 0.0), vec3(1.0 / 2.2));
  // (a power curve below it, so a dark night is dark and never clipped black)
  c = mix(0.45 * pow(c / 0.45, vec3(contrast)), (c - 0.45) * contrast + 0.45, step(0.45, c));
  c = pow(max(c, 0.0), vec3(2.2));
  outputColor = vec4(clamp(c, 0.0, 1.0), inputColor.a);
}`
export class GradeEffect extends Effect {
  constructor() {
    super('GradeEffect', gradeFrag, {
      uniforms: new Map([
        ['saturation', new THREE.Uniform(1.1)],
        ['contrast', new THREE.Uniform(1.22)],
        ['warmth', new THREE.Uniform(0.45)],
        ['coolShadows', new THREE.Uniform(0.3)],
        ['tint', new THREE.Uniform(new THREE.Vector3(1, 1, 1))],
      ]),
    })
  }
  set(k, v) {
    const u = this.uniforms.get(k)
    if (u.value?.isVector3) u.value.copy(v)
    else u.value = v
  }
}

// Draws the first-person arms and weapon (a VMLayer) over the world, with
// the depth cleared so they never sink into a wall. It sits before the
// effect pass, so bloom, tone mapping and the grade treat them like
// everything else.
class OverlayPass extends Pass {
  constructor(pipe) {
    super('OverlayPass')
    this.pipe = pipe
    this.needsSwap = false
  }
  render(renderer, inputBuffer) {
    const o = this.pipe.overlay
    if (!o || !o.visible) return
    renderer.setRenderTarget(this.renderToScreen ? null : inputBuffer)
    renderer.clearDepth()
    const auto = renderer.shadowMap.autoUpdate
    renderer.shadowMap.autoUpdate = false
    renderer.render(o.scene, o.camera)
    renderer.shadowMap.autoUpdate = auto
  }
}

export const QUALITY = {
  low: { label: 'Low', dpr: 1, shadow: 1024, ao: null, bloom: false, smaa: SMAAPreset.LOW, tilt: false, grain: false },
  medium: { label: 'Medium', dpr: 1, shadow: 1024, ao: 'Low', aoHalf: true, bloom: true, smaa: SMAAPreset.MEDIUM, tilt: false, grain: true },
  high: { label: 'High', dpr: 1.5, shadow: 2048, ao: 'Medium', aoHalf: true, bloom: true, smaa: SMAAPreset.HIGH, tilt: true, grain: true },
  ultra: { label: 'Ultra', dpr: 2, shadow: 4096, ao: 'High', aoHalf: false, bloom: true, smaa: SMAAPreset.ULTRA, tilt: true, grain: true },
}

// A phone packs three pixels where a monitor has one, so it draws finer; what
// it cannot afford is ambient occlusion, which its kind of graphics chip is
// slow at, below High.
const PHONE = {
  low: { ...QUALITY.low, dpr: 1.3 },
  medium: { ...QUALITY.medium, dpr: 1.7, ao: null, smaa: SMAAPreset.LOW },
  high: { ...QUALITY.high, dpr: 2, ao: 'Low', smaa: SMAAPreset.MEDIUM },
  ultra: { ...QUALITY.ultra, dpr: 2.5, shadow: 2048, ao: 'Medium', aoHalf: true, smaa: SMAAPreset.HIGH },
}

export class Pipeline {
  constructor(canvas) {
    this.renderer = new THREE.WebGLRenderer({ canvas, antialias: false, stencil: false, powerPreference: 'high-performance' })
    const r = this.renderer
    r.outputColorSpace = THREE.SRGBColorSpace
    r.toneMapping = THREE.NoToneMapping
    r.shadowMap.enabled = true
    r.shadowMap.type = THREE.PCFShadowMap
    // checking every new shader for errors waits on the graphics card each
    // time, a visible hitch; ?shaders turns the check back on for debugging
    r.debug.checkShaderErrors = /[?&]shaders\b/.test(location.search)
    this.quality = 'high'
    this.tiltShift = true
    this.composers = new Map()
    // the first-person arms and weapon, when shown (see vmlayer.js)
    this.overlay = null
    // first person: no tilt-shift (it blurs what is right in front of you)
    this.firstPerson = false
    this.exposure = 1
    this.size = { w: 1, h: 1 }
    // automatic resolution: a slow machine trades a little sharpness for a
    // steady frame rate, and gets it back when frames are quick again
    this.dyn = { on: true, scale: 1, ema: 1 / 60, t: 0 }
  }
  // Is this a laptop or phone's built-in graphics (as far as the browser says)?
  integratedGPU() {
    try {
      const gl = this.renderer.getContext()
      const ext = gl.getExtension('WEBGL_debug_renderer_info')
      const name = String(ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : gl.getParameter(gl.RENDERER)).toLowerCase()
      if (/nvidia|geforce|quadro|rtx|gtx|radeon rx|radeon pro|apple m[0-9]/.test(name)) return false
      return /intel|iris|uhd|hd graphics|radeon\(tm\) graphics|vega [0-9] |mali|adreno|powervr|swiftshader|llvmpipe/.test(name)
    } catch {
      return false
    }
  }
  setQuality(q) {
    this.quality = QUALITY[q] ? q : 'high'
    this.renderer.setPixelRatio(this.ratio())
    this.renderer.shadowMap.enabled = true
    for (const c of this.composers.values()) c.composer.dispose()
    this.composers.clear()
    this.resize(this.size.w, this.size.h)
  }
  get Q() {
    return (screenIs.phone ? PHONE : QUALITY)[this.quality]
  }
  ratio() {
    return Math.min(window.devicePixelRatio || 1, this.Q.dpr) * (this.dyn.on ? this.dyn.scale : 1)
  }
  setAutoRes(on) {
    if (this.dyn.on === on) return
    this.dyn.on = on
    this.dyn.scale = 1
    this.renderer.setPixelRatio(this.ratio())
    this.resize(this.size.w, this.size.h)
  }
  // called once per drawn frame
  adapt(dt) {
    const d = this.dyn
    // hitches (a loading card, a tab switch) say nothing about the steady rate
    if (!d.on || !(dt > 0) || dt > 0.25) return
    d.ema += (dt - d.ema) * 0.05
    d.t += dt
    d.since = (d.since || 0) + dt
    if (d.t < 2.5) return
    d.t = 0
    let k = d.scale
    // a step up that has to come straight back down doubles the wait before
    // the next try (every step reallocates all the screen buffers)
    d.upWait ??= 5
    if (d.ema > 1 / 42 && k > 0.6) {
      k = Math.max(0.6, k - 0.1)
      if (d.lastUp && d.since < 8) d.upWait = Math.min(120, d.upWait * 2)
      d.lastUp = false
    } else if (d.ema < 1 / 56 && k < 1 && d.since > d.upWait) {
      k = Math.min(1, k + 0.1)
      d.lastUp = true
    }
    // drawing smaller was not enough: say so, and let the game turn effects down
    d.slow = d.scale <= 0.6 && d.ema > 1 / 27 ? (d.slow || 0) + 1 : 0
    if (d.slow >= 4) {
      d.slow = 0
      this.onSlow?.()
    }
    if (k === d.scale) return
    d.since = 0
    d.scale = Math.round(k * 10) / 10
    this.renderer.setPixelRatio(this.ratio())
    this.resize(this.size.w, this.size.h)
  }
  resize(w, h) {
    this.size = { w, h }
    this.renderer.setSize(w, h, false)
    // the composer sizes every pass, ambient occlusion included, to the
    // drawing buffer (CSS size times pixel ratio and the automatic scale).
    // Sizing the AO again here to the CSS size left it on a different grid
    // to the depth it reads: its darkening landed beside things, as dark
    // copies of people, posts and crates all over the ground.
    for (const c of this.composers.values()) c.composer.setSize(w, h)
  }
  composerFor(scene, camera) {
    let c = this.composers.get(scene)
    if (c) return c
    const Q = this.Q
    const composer = new EffectComposer(this.renderer, { frameBufferType: THREE.HalfFloatType, multisampling: 0 })
    composer.addPass(new RenderPass(scene, camera))
    let ao = null
    if (Q.ao) {
      ao = new N8AOPostPass(scene, camera, this.size.w, this.size.h)
      ao.setQualityMode(Q.ao)
      // contact shading, not a second shadow: the vertex ground-AO and the
      // shadow maps already darken plenty, and strong AO here smears dark
      // halos round everything
      ao.configuration.aoRadius = 1.2
      ao.configuration.distanceFalloff = 1.0
      ao.configuration.intensity = 1.7
      ao.configuration.color = new THREE.Color('#1c140c')
      ao.configuration.halfRes = !!Q.aoHalf
      ao.configuration.gammaCorrection = false
      // left to itself N8AO spots any transparent material (glass, smoke,
      // roofs fading out) and draws the whole scene twice more every frame,
      // shadow maps and all, to keep occlusion off it: a third of the frame
      // for a difference you can't see from a camp camera
      ao.autoDetectTransparency = false
      ao.configuration.transparencyAware = false
      composer.addPass(ao)
    }
    // fog of war for scenes that ask for it (supply runs): its own pass on HDR
    // colour, so bloom and the grade only ever see what the squad can see
    let fow = null
    if (scene.userData.fowUniforms) {
      fow = new FowEffect(scene.userData.fowUniforms)
      fow.mainCamera = camera
      composer.addPass(new EffectPass(camera, fow))
    }
    composer.addPass(new OverlayPass(this))
    // HDR to display: exposure, bloom (scaled with the exposure in render(),
    // so a lamp glows the same by day and by night), AgX tone mapping and
    // the grade, all in one pass
    const exposure = new ExposureEffect(this.exposure)
    const effects = [exposure]
    let bloom = null
    if (Q.bloom) {
      bloom = new BloomEffect({ mipmapBlur: true, luminanceThreshold: BLOOM.threshold, luminanceSmoothing: 0.35, intensity: BLOOM.intensity, radius: 0.7, levels: 5 })
      effects.push(bloom)
    }
    const tone = new ToneMappingEffect({ mode: ToneMappingMode.AGX })
    const grade = new GradeEffect()
    effects.push(tone, grade)
    composer.addPass(new EffectPass(camera, ...effects))
    // anti-aliasing on the tone-mapped picture, before anything blurs or
    // dithers it; the lens (focus, vignette, grain) comes last
    const lens = () => {
      const fx = [new VignetteEffect({ offset: 0.32, darkness: 0.5 })]
      if (Q.grain) {
        const noise = new NoiseEffect({ premultiply: true, blendFunction: BlendFunction.SCREEN })
        noise.blendMode.opacity.value = 0.028
        fx.push(noise)
      }
      return fx
    }
    let tilt = null
    let tiltPass = null
    let lensPass = null
    const smaa = new SMAAEffect({ preset: Q.smaa })
    if (Q.tilt && this.tiltShift) {
      composer.addPass(new EffectPass(camera, smaa))
      tilt = new TiltShiftEffect({ offset: 0.0, rotation: 0, focusArea: 1.35, feather: 0.5, kernelSize: KernelSize.SMALL, resolutionScale: 0.5 })
      // kept here, not on the effect: a pass held by its own effect would
      // make dispose() chase itself round in circles
      tiltPass = new EffectPass(camera, tilt, ...lens())
      // first person turns the focus off but keeps the lens
      lensPass = new EffectPass(camera, ...lens())
      lensPass.enabled = false
      composer.addPass(tiltPass)
      composer.addPass(lensPass)
      tiltPass.renderToScreen = true
      lensPass.renderToScreen = false
    } else composer.addPass(new EffectPass(camera, smaa, ...lens()))
    composer.setSize(this.size.w, this.size.h)
    c = { composer, ao, bloom, grade, exposure, tilt, tiltPass, lensPass, tone, fow }
    this.composers.set(scene, c)
    return c
  }
  render(scene, camera, dt) {
    const c = this.composerFor(scene, camera)
    const exp = this.exposure * (this.exposureMul ?? 1)
    // the composer only sends its last pass to the screen: whichever of the
    // two lens passes is on this frame has to be that one
    if (c.tiltPass && c.tiltPass.enabled === this.firstPerson) {
      c.tiltPass.enabled = !this.firstPerson
      c.tiltPass.renderToScreen = !this.firstPerson
      c.lensPass.enabled = this.firstPerson
      c.lensPass.renderToScreen = this.firstPerson
    }
    // bloom reads the picture before exposure: scale its threshold and
    // strength by the exposure so it sees what the eye sees. Up close a
    // sunlit white wall fills the view: only lights should glow
    if (c.bloom) {
      const lm = c.bloom.luminanceMaterial
      const t = (this.firstPerson ? BLOOM.fpThreshold : BLOOM.threshold) / Math.max(0.05, exp)
      if (Math.abs(lm.threshold - t) > 1e-3) lm.threshold = t
      c.bloom.intensity = (c.bloomMul ?? 1) * BLOOM.intensity * Math.min(1.6, exp)
    }
    c.exposure.uniforms.get('exposure').value = exp
    c.composer.render(dt)
  }
  // Called by scenes to tune the look per time of day.
  grade(scene, { saturation, contrast, warmth, tint, bloom }) {
    const c = this.composers.get(scene)
    if (!c) return
    if (saturation != null) c.grade.set('saturation', saturation)
    if (contrast != null) c.grade.set('contrast', contrast)
    if (warmth != null) c.grade.set('warmth', warmth)
    if (tint) c.grade.set('tint', tint)
    if (bloom != null) c.bloomMul = bloom
  }
  forget(scene) {
    const c = this.composers.get(scene)
    if (c) {
      c.composer.dispose()
      this.composers.delete(scene)
    }
  }
}
