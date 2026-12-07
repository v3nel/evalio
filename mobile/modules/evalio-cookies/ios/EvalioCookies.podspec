Pod::Spec.new do |s|
  s.name           = 'EvalioCookies'
  s.version        = '1.0.0'
  s.summary        = 'Pont de cookies WebView / fetch pour Evalio'
  s.description    = 'Recopie la session de la WebView de connexion CAS vers le magasin de cookies de fetch.'
  s.author         = 'Evalio'
  s.homepage       = 'https://docs.expo.dev/modules/'
  s.platforms      = { :ios => '15.1' }
  s.source         = { git: '' }
  s.static_framework = true

  s.dependency 'ExpoModulesCore'

  s.pod_target_xcconfig = {
    'DEFINES_MODULE' => 'YES',
  }

  s.source_files = "**/*.{h,m,mm,swift,hpp,cpp}"
end
