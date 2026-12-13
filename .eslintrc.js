const FEATURES = ['camera', 'guided', 'gallery', 'editor', 'settings'];

const NATIVE_BINDING_PATHS = [
  {
    name: 'react-native',
    importNames: ['TurboModuleRegistry', 'requireNativeComponent'],
    message:
      'Import TurboModuleRegistry and requireNativeComponent only inside src/native/ (docs/MODULE_BOUNDARIES.md).',
  },
];

function relativeImportGlobs(targets, maxDepth = 4) {
  const globs = [];
  for (const target of targets) {
    globs.push(`**/src/${target}`, `**/src/${target}/**`);
    for (let depth = 1; depth <= maxDepth; depth += 1) {
      const prefix = '../'.repeat(depth);
      globs.push(`${prefix}${target}`, `${prefix}${target}/**`);
    }
  }
  return globs;
}

const featureOverrides = FEATURES.map(feature => {
  const otherFeatures = FEATURES.filter(other => other !== feature);
  return {
    files: [`src/features/${feature}/**`],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          paths: NATIVE_BINDING_PATHS,
          patterns: [
            {
              group: [
                ...relativeImportGlobs(otherFeatures),
                ...relativeImportGlobs(['features']),
              ],
              message: `src/features/${feature}/ may import only src/shared/*, src/native/*, and its own internals (docs/MODULE_BOUNDARIES.md).`,
            },
          ],
        },
      ],
    },
  };
});

module.exports = {
  root: true,
  extends: '@react-native',
  ignorePatterns: [
    'ios/build/**',
    'android/build/**',
    'android/app/build/**',
    'vendor/**',
  ],
  rules: {
    'no-restricted-imports': ['error', { paths: NATIVE_BINDING_PATHS }],
  },
  overrides: [
    ...featureOverrides,
    {
      files: ['src/shared/**'],
      rules: {
        'no-restricted-imports': [
          'error',
          {
            paths: NATIVE_BINDING_PATHS,
            patterns: [
              {
                group: relativeImportGlobs(['features', 'native']),
                message:
                  'src/shared/ may import external libraries and src/shared/ internals only (docs/MODULE_BOUNDARIES.md).',
              },
            ],
          },
        ],
      },
    },
    {
      files: ['src/native/**'],
      rules: {
        'no-restricted-imports': [
          'error',
          {
            patterns: [
              {
                group: relativeImportGlobs(['features']),
                message:
                  'src/native/ may import only react-native and src/shared/* types (docs/MODULE_BOUNDARIES.md).',
              },
            ],
          },
        ],
      },
    },
  ],
};
